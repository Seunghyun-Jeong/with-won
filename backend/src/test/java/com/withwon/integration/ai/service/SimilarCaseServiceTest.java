package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CaseDecision.Kind;
import com.withwon.integration.ai.dto.CaseDecision.RejectKind;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskKnown;
import com.withwon.integration.ai.dto.MaskInput;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.service.SimilarCaseService.Subject;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

// 비슷한 사례 AI 비교 설명. 근거는 두 사건의 요약 문장이고 점수와 비율은 LLM이 내지 않는다.
class SimilarCaseServiceTest {

    private static final Subject CURRENT = new Subject(List.of("신분증을 줌"), null,
            List.of("[피해자]는 검찰을 사칭한 전화를 받았다.", "[피해자]는 300만원을 [받은계좌1]로 이체했다."));
    private static final Subject CASE_1 = new Subject(List.of("신분증을 줌", "스미싱 링크를 누름"), "승인, 배상비율 30%",
            List.of("[피해자]는 택배 문자의 링크를 눌러 앱을 설치했다.", "[피해자]는 500만원을 이체했다."));
    private static final Subject CASE_2 = new Subject(List.of(), "반려(제외 사유)", List.of("[피해자]는 중고거래 대금을 보냈다."));

    private static String item(String text, String... evidence) {
        return "{\"text\": \"" + text + "\", \"evidence\": [" + String.join(",", evidence) + "]}";
    }

    private static String caseNode(int caseNo, List<String> common, List<String> differences) {
        return "{\"caseNo\": " + caseNo + ", \"commonPoints\": [" + String.join(",", common) + "], \"differences\": ["
                + String.join(",", differences) + "]}";
    }

    private static String answer(String... cases) {
        return "{\"cases\": [" + String.join(",", cases) + "]}";
    }

    // fragment 번호: 현재 사건 1, 2, 사례 1이 3, 4, 사례 2가 5
    private static final String VALID = answer(
            caseNode(1, List.of(item("둘 다 이체를 했다", ev(2, "300만원을 [받은계좌1]로 이체했다"), ev(4, "500만원을 이체했다"))),
                    List.of(item("사례 1은 앱을 설치했다", ev(3, "링크를 눌러 앱을 설치했다")))),
            caseNode(2, List.of(), List.of(item("사례 2는 중고거래다", ev(5, "중고거래 대금을 보냈다")))));

    private SimilarResult run(FakeLlm llm) {
        return new SimilarCaseService(llm).compare(CURRENT, List.of(CASE_1, CASE_2));
    }

    @Test
    void 입력에_현재_사건과_과거_사건의_문장_태그_결정이_들어간다() {
        FakeLlm llm = new FakeLlm(VALID);

        run(llm);

        String input = llm.inputs.getFirst();
        assertThat(input).contains("택배 문자의 링크를 눌러 앱을 설치했다", "중고거래 대금을 보냈다", "검찰을 사칭한 전화를 받았다")
                .contains("참고 사례의 결정: 승인, 배상비율 30%", "참고 사례의 결정: 반려(제외 사유)")
                .contains("스미싱 링크를 누름");
        assertThat(input).contains("#1 [피해자]는 검찰을 사칭한", "#3 [피해자]는 택배 문자", "#5 [피해자]는 중고거래");
    }

    @Test
    void 요약_문장을_번호_마스킹한_글만_들어가고_마스킹에_실패한_문장은_빠진다() {
        MaskService masker = new MaskService();
        List<String> masked = masker.mask(List.of(
                new MaskInput(null, "[피해자]는 주민번호 900512-1234567을 불러 줬다."),
                new MaskInput(null, "[피해자]는 300만원을 이체했다.")), new MaskKnown(List.of(), List.of()));
        FakeLlm llm = new FakeLlm(answer(caseNode(1, List.of(), List.of())));

        new SimilarCaseService(llm).compare(new Subject(List.of(), null, masked),
                List.of(new Subject(List.of(), "반려", List.of("[피해자]는 이체했다."))));

        assertThat(llm.inputs.getFirst()).doesNotContain("1234567").doesNotContain("900512-1234567").contains("300만원을 이체했다");
    }

    @Test
    void 마스킹에_실패한_문장은_보내지_않는다() {
        FakeLlm llm = new FakeLlm(answer(caseNode(1, List.of(), List.of())));

        new SimilarCaseService(llm).compare(new Subject(List.of(), null, java.util.Arrays.asList("보낼 문장", null)),
                List.of(new Subject(List.of(), "반려", List.of("사례 문장"))));

        assertThat(llm.inputs.getFirst()).contains("보낼 문장", "사례 문장");
        assertThat(llm.inputs.getFirst()).doesNotContain("null");
    }

    @Test
    void 사례마다_공통점과_차이점에_근거_검증_상태가_붙는다() {
        SimilarResult result = run(new FakeLlm(VALID));

        assertThat(result.failure()).isNull();
        assertThat(result.cases()).extracting(SimilarResult.CaseComparison::caseNo).containsExactly(1, 2);
        var first = result.cases().getFirst();
        assertThat(first.commonPoints().getFirst().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(first.differences().getFirst().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(result.cases().get(1).commonPoints()).isEmpty();
    }

    @Test
    void 근거_인용문이_보낸_문장에_없으면_근거_없음이다() {
        String bad = answer(
                caseNode(1, List.of(item("지어낸 공통점", ev(2, "문장에 없는 말"))), List.of()),
                caseNode(2, List.of(), List.of()));

        SimilarResult result = run(new FakeLlm(bad));

        assertThat(result.cases().getFirst().commonPoints().getFirst().status()).isEqualTo(EvidenceStatus.NO_EVIDENCE);
    }

    @Test
    void 근거에_없는_금액이_문장에_있으면_근거_확인_필요다() {
        String sum = answer(
                caseNode(1, List.of(item("둘이 합쳐 800만원을 이체했다", ev(2, "300만원을 [받은계좌1]로 이체했다"))), List.of()),
                caseNode(2, List.of(), List.of()));

        SimilarResult result = run(new FakeLlm(sum));

        var finding = result.cases().getFirst().commonPoints().getFirst();
        assertThat(finding.status()).isEqualTo(EvidenceStatus.NEEDS_CHECK);
        assertThat(finding.unverifiedAmounts()).containsExactly("800만원");
    }

    @Test
    void 근거를_문장_번호로_되돌릴_수_있다() {
        SimilarResult result = run(new FakeLlm(VALID));

        assertThat(result.sentences()).containsExactly(
                new SimilarResult.SentenceRef(0, 1), new SimilarResult.SentenceRef(0, 2),
                new SimilarResult.SentenceRef(1, 1), new SimilarResult.SentenceRef(1, 2),
                new SimilarResult.SentenceRef(2, 1));
    }

    @Test
    void 사례_번호는_스키마_enum으로_묶는다() {
        FakeLlm llm = new FakeLlm(VALID);

        run(llm);

        assertThat(llm.schemas.getFirst()).contains("\"enum\": [1, 2]");
    }

    @Test
    void 사례_번호가_틀리거나_빠지면_형식_오류로_다시_요청한다() {
        String outOfRange = answer(caseNode(1, List.of(), List.of()), caseNode(3, List.of(), List.of()));
        FakeLlm llm = new FakeLlm(outOfRange, VALID);

        SimilarResult result = run(llm);

        assertThat(result.failure()).isNull();
        assertThat(llm.inputs).hasSize(2);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류", "caseNo 3", "caseNo 2가 없음");
    }

    @Test
    void 형식_오류가_계속되면_FORMAT_실패로_끝난다() {
        String bad = answer(caseNode(1, List.of(), List.of()));

        SimilarResult result = run(new FakeLlm(bad, bad, bad));

        assertThat(result.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(result.cases()).isNull();
        assertThat(result.calls()).hasSize(3);
    }

    @Test
    void 거절과_호출_오류는_실패로_반환한다() {
        assertThat(run(new FakeLlm(FakeLlm.REFUSE)).failure().kind()).isEqualTo(LlmFailure.Kind.REFUSED);
        assertThat(run(new FakeLlm(FakeLlm.ERROR)).failure().kind()).isEqualTo(LlmFailure.Kind.CALL_ERROR);
        assertThat(run(new FakeLlm(FakeLlm.TEMPORARY)).failure().retryable()).isTrue();
    }

    @Test
    void 결정_문장은_승인_비율_또는_반려_종류다() {
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.APPROVED, new BigDecimal("30.00"), BigDecimal.TEN, null)))
                .isEqualTo("승인, 배상비율 30%");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.APPROVED, new BigDecimal("37.50"), BigDecimal.TEN, null)))
                .isEqualTo("승인, 배상비율 37.5%");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.REJECTED, null, null, RejectKind.EXCLUDED)))
                .isEqualTo("반려(제외 사유)");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.REJECTED, null, null, RejectKind.GROSS_NEGLIGENCE)))
                .isEqualTo("반려(중과실)");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.REJECTED, null, null, null))).isEqualTo("반려");
    }
}
