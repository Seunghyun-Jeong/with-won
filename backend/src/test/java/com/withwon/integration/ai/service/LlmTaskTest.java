package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskLabel;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 호출 오류, 거절, 형식 오류가 실패 종류로 구분되고, 예외로 끝나도 그때까지의 호출 기록이 남는지 본다.
class LlmTaskTest {

    private static LlmTask task(FakeLlm llm) {
        return new LlmTask(llm, "system", "{}", "test-v1", root -> root.has("ok") ? List.of() : List.of("ok 필드 없음"));
    }

    @Test
    void 두_번째_호출이_오류로_끝나도_첫_호출_기록이_남고_호출_오류로_반환한다() {
        FakeLlm llm = new FakeLlm("JSON 아님", FakeLlm.ERROR);

        LlmTask.Run run = task(llm).run(List.of(), List.of());

        assertThat(run.answer()).isNull();
        assertThat(run.calls()).hasSize(2);
        assertThat(run.calls().get(0).output()).isEqualTo("JSON 아님");
        assertThat(run.calls().get(1).model()).isNull();
        assertThat(run.calls().get(1).output()).isNull();
        assertThat(run.failure().kind()).isEqualTo(LlmFailure.Kind.CALL_ERROR);
        assertThat(run.failure().retryable()).isFalse();
        assertThat(run.failure().message()).startsWith("IllegalStateException: ");
    }

    @Test
    void 일시적_호출_오류는_다시_시도할_수_있다고_표시한다() {
        LlmTask.Run run = task(new FakeLlm(FakeLlm.TEMPORARY)).run(List.of(), List.of());

        assertThat(run.failure().kind()).isEqualTo(LlmFailure.Kind.CALL_ERROR);
        assertThat(run.failure().retryable()).isTrue();
        assertThat(run.calls()).hasSize(1);
    }

    @Test
    void 거절은_거절로_구분하고_다시_시도하지_않는다() {
        LlmTask.Run run = task(new FakeLlm(FakeLlm.REFUSE)).run(List.of(), List.of());

        assertThat(run.failure().kind()).isEqualTo(LlmFailure.Kind.REFUSED);
        assertThat(run.failure().retryable()).isFalse();
        assertThat(run.failure().message()).isEqualTo("LLM 거절: cyber");
    }

    @Test
    void 형식_오류가_계속되면_형식_오류로_구분한다() {
        String[] wrong = new String[LlmTask.FORMAT_RETRIES + 1];
        java.util.Arrays.fill(wrong, "{}");

        LlmTask.Run run = task(new FakeLlm(wrong)).run(List.of(), List.of());

        assertThat(run.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(run.failure().retryable()).isFalse();
        assertThat(run.failure().message()).startsWith("형식 오류");
        assertThat(run.calls()).hasSize(LlmTask.FORMAT_RETRIES + 1);
    }

    private static final List<EvidenceFragment> FRAGMENTS = List.of(
            new EvidenceFragment(1, "이체내역", null, null, "[받은계좌2]로 -3,000,000원 이체, 예금주 [예금주2]"));
    private static final List<MaskLabel> LABELS = List.of(
            new MaskLabel("[받은계좌1]", MaskLabel.Kind.ACCOUNT, "482901-01-336417"),
            new MaskLabel("[받은계좌2]", MaskLabel.Kind.ACCOUNT, "110-472-836150"),
            new MaskLabel("[예금주2]", MaskLabel.Kind.PERSON, "박민수"));

    private static FindingText check(String text, String quote) throws Exception {
        LlmTask.Run run = task(new FakeLlm("{\"ok\":1}")).run(FRAGMENTS, LABELS);
        JsonNode item = JsonMapper.shared().readTree(
                "{\"text\":\"" + text + "\",\"evidence\":[{\"fragmentId\":1,\"quote\":\"" + quote + "\"}]}");
        return run.check(item, "text");
    }

    @Test
    void 확인된_근거_인용문의_가명_라벨은_실제_값으로_바꿔_quote에_넣고_maskedQuote는_LLM이_쓴_그대로다() throws Exception {
        FindingText f = check("이체했다", "[받은계좌2]로 -3,000,000원 이체, 예금주 [예금주2]");

        assertThat(f.evidence()).singleElement().satisfies(e -> {
            assertThat(e.verified()).isTrue();
            assertThat(e.quote()).isEqualTo("110-472-836150으로 -3,000,000원 이체, 예금주 박민수");
            assertThat(e.maskedQuote()).isEqualTo("[받은계좌2]로 -3,000,000원 이체, 예금주 [예금주2]");
        });
    }

    @Test
    void 보낸_텍스트에_없던_라벨은_quote에도_그대로_남는다() throws Exception {
        FindingText f = check("이체했다", "[받은계좌1]로 이체");

        assertThat(f.evidence()).singleElement().satisfies(e -> {
            assertThat(e.verified()).isFalse();
            assertThat(e.quote()).isEqualTo("[받은계좌1]로 이체");
            assertThat(e.maskedQuote()).isEqualTo("[받은계좌1]로 이체");
        });
    }

    @Test
    void 인용문을_바꿔_저장해도_검증_결과는_그대로다() throws Exception {
        assertThat(check("이체했다", "[받은계좌2]로 -3,000,000원").status()).isEqualTo(EvidenceStatus.VERIFIED);

        FindingText wrongAmount = check("5,000,000원을 이체했다", "[받은계좌2]로 -3,000,000원");
        assertThat(wrongAmount.status()).isEqualTo(EvidenceStatus.NEEDS_CHECK);
        assertThat(wrongAmount.unverifiedAmounts()).containsExactly("5,000,000원");
    }
}
