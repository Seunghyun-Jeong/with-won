package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.incident.FraudType;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FraudTypeResult;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskLabel;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 사건 분류(수법) 작업. 근거 검증과 형식 오류 재요청은 다른 LLM 작업과 같은 LlmTask다.
class FraudTypeServiceTest {

    // 마스킹된 텍스트다. 3번은 마스킹에 실패해 masked_text가 null인 fragment.
    private static final List<EvidenceFragment> FRAGMENTS = List.of(
            new EvidenceFragment(1, "피해구제신청서", null, null, "서울중앙지방검찰청 수사관이라는 사람에게서 전화를 받았습니다."),
            new EvidenceFragment(2, "피해구제신청서", null, null, "[피해자] 명의 계좌가 범죄에 연루됐다고 했습니다."),
            new EvidenceFragment(3, "이체내역캡처", null, null, null));

    private static final List<MaskLabel> LABELS = List.of(new MaskLabel("[피해자]", MaskLabel.Kind.PERSON, "김우리"));

    private static String answer(String fraudType, String reason, String... evidence) {
        return "{\"fraudType\": \"" + fraudType + "\", \"reason\": \"" + reason + "\", \"evidence\": [" + String.join(",", evidence) + "]}";
    }

    private static final String AGENCY = answer("AGENCY_IMPERSONATION", "검찰 수사관을 사칭해 [피해자] 계좌가 연루됐다고 했다",
            ev(1, "서울중앙지방검찰청 수사관이라는 사람에게서 전화를 받았습니다"), ev(2, "명의 계좌가 범죄에 연루됐다고 했습니다"));

    @Test
    void 정상_응답은_수법과_근거_검증된_이유를_반환한다() {
        FakeLlm llm = new FakeLlm(AGENCY);

        FraudTypeResult result = new FraudTypeService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.failure()).isNull();
        assertThat(result.fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(result.reason().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(result.reason().displayText()).isEqualTo("검찰 수사관을 사칭해 김우리 계좌가 연루됐다고 했다");
        assertThat(result.calls()).singleElement()
                .satisfies(c -> assertThat(c.promptVersion()).isEqualTo(FraudTypeService.PROMPT_VERSION));
    }

    @Test
    void 근거가_틀린_이유는_근거_확인_필요로_남고_수법은_그대로다() {
        FraudTypeResult partial = new FraudTypeService(new FakeLlm(answer("AGENCY_IMPERSONATION", "검찰 사칭이다",
                ev(1, "서울중앙지방검찰청 수사관이라는 사람에게서 전화를 받았습니다"), ev(2, "없는 글")))).classify(FRAGMENTS, LABELS);
        FraudTypeResult none = new FraudTypeService(new FakeLlm(answer("AGENCY_IMPERSONATION", "검찰 사칭이다", ev(1, "없는 글"))))
                .classify(FRAGMENTS, LABELS);

        assertThat(partial.fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(partial.reason().status()).isEqualTo(EvidenceStatus.NEEDS_CHECK);
        assertThat(none.fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(none.reason().status()).isEqualTo(EvidenceStatus.NO_EVIDENCE);
    }

    @Test
    void 목록_밖_값이면_틀린_점을_알려_다시_요청하고_다음_답을_쓴다() {
        FakeLlm llm = new FakeLlm(answer("ROMANCE_SCAM", "로맨스 스캠이다", ev(1, "수사관이라는 사람")), AGENCY);

        FraudTypeResult result = new FraudTypeService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.failure()).isNull();
        assertThat(result.fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류").contains("ROMANCE_SCAM");
        assertThat(result.calls()).hasSize(2);
    }

    @Test
    void 계속_목록_밖이면_형식_오류로_실패한다() {
        String wrong = answer("ROMANCE_SCAM", "로맨스 스캠이다", ev(1, "수사관이라는 사람"));

        FraudTypeResult result = new FraudTypeService(new FakeLlm(wrong, wrong, wrong)).classify(FRAGMENTS, LABELS);

        assertThat(result.fraudType()).isNull();
        assertThat(result.reason()).isNull();
        assertThat(result.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(result.calls()).hasSize(LlmTask.FORMAT_RETRIES + 1);
    }

    @Test
    void 거절하면_다시_요청하지_않고_실패로_반환한다() {
        FakeLlm llm = new FakeLlm(FakeLlm.REFUSE);

        FraudTypeResult result = new FraudTypeService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.failure().kind()).isEqualTo(LlmFailure.Kind.REFUSED);
        assertThat(llm.inputs).hasSize(1);
    }

    @Test
    void 마스킹에_실패한_fragment는_보내지_않는다() {
        FakeLlm llm = new FakeLlm(AGENCY);

        new FraudTypeService(llm).classify(FRAGMENTS, LABELS);

        assertThat(llm.inputs.getFirst()).contains("#1 ").contains("#2 ").doesNotContain("#3 ");
    }

    @Test
    void 스키마_enum과_프롬프트에_수법이_모두_있다() {
        FakeLlm llm = new FakeLlm(AGENCY);

        new FraudTypeService(llm).classify(FRAGMENTS, LABELS);

        for (FraudType type : FraudType.values()) {
            assertThat(llm.schemas.getFirst()).contains("\"" + type.name() + "\"");
            assertThat(FraudTypeService.SYSTEM).contains(type.name());
        }
        assertThat(Arrays.stream(FraudType.values()).map(Enum::name)).hasSize(5);
    }
}
