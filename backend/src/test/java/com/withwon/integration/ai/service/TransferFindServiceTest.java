package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.TransferFindResult;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

// 코드 정규식이 놓친 이체를 LLM이 찾고 코드가 검증하는 작업. 근거 검증, 형식 오류 재요청은 다른 LLM 작업과 같은 LlmTask다.
class TransferFindServiceTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 15, 10);
    private static final List<SelectedTransfer> SELECTED = List.of(
            new SelectedTransfer("국민은행", "94180200275816", 6_700_000L, AT),
            new SelectedTransfer("하나은행", "62030881527507", 5_000_000L, AT.plusMinutes(13)),
            new SelectedTransfer("카카오뱅크", "3333279014462", 3_000_000L, AT.plusHours(3)));

    private static final List<MaskLabel> LABELS = List.of(
            new MaskLabel("[받은계좌1]", MaskLabel.Kind.ACCOUNT, "94180200275816"),
            new MaskLabel("[받은계좌2]", MaskLabel.Kind.ACCOUNT, "62030881527507"),
            new MaskLabel("[받은계좌3]", MaskLabel.Kind.ACCOUNT, "3333279014462"),
            new MaskLabel("[피해자계좌]", MaskLabel.Kind.ACCOUNT, "1002-829-146375"),
            new MaskLabel("[피해자]", MaskLabel.Kind.PERSON, "한소윤"));

    // 사건사고사실확인원 사고개요의 마스킹된 글. 세 번째 이체는 "원," 뒤가 아니라 정규식이 놓치는 자리에 있다.
    private static final List<EvidenceFragment> FRAGMENTS = List.of(
            fragment(1, "사고개요"),
            fragment(2, "(신고내용)"),
            fragment(3, "성명불상 피의자가 정부24 과태료 사전통지를 사칭한 문자로 악성 앱을 설치하게 한 뒤 [피해자] 명의 우리은"),
            fragment(4, "행 계좌([피해자계좌])에서 국민은행 [받은계좌1](예금주 [예금주1])로 6,700,000원, 하나은"),
            fragment(5, "행 [받은계좌2](예금주 [예금주2])로 5,000,000원을 이체하고, 금융회사 직원을 사칭하여 대출 취소"),
            fragment(6, "상환 명목으로 카카오뱅크 [받은계좌3](예금주 [예금주3])로 3,000,000원을 이체하게 하여 편취하였"),
            fragment(7, "다는 신고임."));

    private static EvidenceFragment fragment(long id, String text) {
        return new EvidenceFragment(id, "사건사고사실확인원", null, null, text);
    }

    private static String answer(String... transfers) {
        return "{\"transfers\": [" + String.join(",", transfers) + "]}";
    }

    private static String transfer(String account, String amount, String... evidence) {
        return "{\"account\": \"" + account + "\", \"amount\": \"" + amount + "\", \"evidence\": ["
                + String.join(",", evidence) + "]}";
    }

    private static final String KAKAO_EVIDENCE = ev(6, "카카오뱅크 [받은계좌3](예금주 [예금주3])로 3,000,000원");
    private static final String KAKAO = answer(transfer("[받은계좌3]", "3,000,000원", KAKAO_EVIDENCE));

    private static TransferFindResult find(FakeLlm llm) {
        return new TransferFindService(llm).find(FRAGMENTS, LABELS, SELECTED);
    }

    @Test
    void 라벨과_금액과_근거가_맞으면_고른_거래의_은행과_실제_계좌로_이체가_나온다() {
        FakeLlm llm = new FakeLlm(answer(
                transfer("[받은계좌1]", "6,700,000원", ev(4, "국민은행 [받은계좌1](예금주 [예금주1])로 6,700,000원")),
                transfer("[받은계좌3]", "3,000,000원", KAKAO_EVIDENCE)));

        TransferFindResult result = find(llm);

        assertThat(result.failure()).isNull();
        assertThat(result.transfers()).containsExactly(
                new FoundTransfer("국민은행", "94180200275816", 6_700_000L, 4),
                new FoundTransfer("카카오뱅크", "3333279014462", 3_000_000L, 6));
        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().getFirst().promptVersion()).isEqualTo(TransferFindService.PROMPT_VERSION);
        assertThat(llm.inputs.getFirst()).contains("#6 상환 명목으로 카카오뱅크 [받은계좌3]");
    }

    @Test
    void 근거_인용문이_글에_없으면_버린다() {
        TransferFindResult result = find(new FakeLlm(answer(
                transfer("[받은계좌3]", "3,000,000원", ev(6, "카카오뱅크로 3,000,000원을 보냈다")))));

        assertThat(result.failure()).isNull();
        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void 금액이_근거_인용문에_없으면_버린다() {
        // 3,000,000원은 같은 조각에 있지만 인용문에는 없다. 인용문이 그 금액을 보여 주지 못하면 근거가 아니다.
        TransferFindResult result = find(new FakeLlm(answer(
                transfer("[받은계좌3]", "3,000,000원", ev(6, "카카오뱅크 [받은계좌3](예금주 [예금주3])로")))));

        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void 금액이_근거와_다르면_버린다() {
        TransferFindResult result = find(new FakeLlm(answer(
                transfer("[받은계좌3]", "30,000,000원", KAKAO_EVIDENCE))));

        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void 라벨이_고른_거래의_계좌가_아니면_버린다() {
        FakeLlm llm = new FakeLlm(answer(
                transfer("[피해자계좌]", "3,000,000원", ev(4, "행 계좌([피해자계좌])에서 국민은행")),
                transfer("[받은계좌9]", "3,000,000원", KAKAO_EVIDENCE),
                transfer("941802-00-275816", "6,700,000원", ev(4, "국민은행 [받은계좌1](예금주 [예금주1])로 6,700,000원"))));

        TransferFindResult result = new TransferFindService(llm).find(FRAGMENTS, LABELS, SELECTED.subList(0, 1));

        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void 고른_거래에_없는_계좌의_이체는_버린다() {
        TransferFindResult result = new TransferFindService(new FakeLlm(KAKAO)).find(FRAGMENTS, LABELS, SELECTED.subList(0, 2));

        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void 일시적_실패는_재시도할_실패로_돌려준다() {
        TransferFindResult result = find(new FakeLlm(FakeLlm.TEMPORARY));

        assertThat(result.transfers()).isEmpty();
        assertThat(result.failure().retryable()).isTrue();
        assertThat(result.calls()).hasSize(1);
    }

    @Test
    void 거절과_형식_오류는_이체_없이_실패로_돌려준다() {
        TransferFindResult refused = find(new FakeLlm(FakeLlm.REFUSE));
        String wrong = "{\"transfers\": \"없음\"}";
        FakeLlm llm = new FakeLlm(wrong, wrong, wrong);
        TransferFindResult malformed = find(llm);

        assertThat(refused.failure().kind()).isEqualTo(LlmFailure.Kind.REFUSED);
        assertThat(refused.failure().retryable()).isFalse();
        assertThat(malformed.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(malformed.transfers()).isEmpty();
        assertThat(malformed.calls()).hasSize(LlmTask.FORMAT_RETRIES + 1);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류").contains("transfers");
    }

    @Test
    void 이체가_없다고_답하면_빈_목록이다() {
        TransferFindResult result = find(new FakeLlm(answer()));

        assertThat(result.failure()).isNull();
        assertThat(result.transfers()).isEmpty();
    }
}
