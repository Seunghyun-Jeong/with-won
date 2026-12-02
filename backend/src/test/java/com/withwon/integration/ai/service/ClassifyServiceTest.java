package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskLabel;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 기타 증빙(EVIDENCE) 자동 분류(직원-5). 근거 검증과 형식 오류 재요청은 다른 LLM 작업과 같은 LlmTask다.
class ClassifyServiceTest {

    // 마스킹된 텍스트다. 3번은 마스킹에 실패해 masked_text가 null인 fragment.
    private static final List<EvidenceFragment> FRAGMENTS = List.of(
            new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null, "사건사고사실확인원"),
            new EvidenceFragment(2, ClassifyService.DOCUMENT, null, null, "피해일시 2026. 11. 16. 신청인 [피해자]"),
            new EvidenceFragment(3, ClassifyService.DOCUMENT, null, null, null));

    private static final List<MaskLabel> LABELS = List.of(new MaskLabel("[피해자]", MaskLabel.Kind.PERSON, "김우리"));

    private static String answer(String documentType, String reason, String... evidence) {
        return "{\"documentType\": \"" + documentType + "\", \"reason\": \"" + reason + "\", \"evidence\": ["
                + String.join(",", evidence) + "]}";
    }

    private static final String POLICE = answer("INCIDENT_CONFIRMATION", "제목이 사건사고사실확인원이고 [피해자]의 피해일시가 적혀 있다",
            ev(1, "사건사고사실확인원"), ev(2, "피해일시 2026. 11. 16."));

    @Test
    void 정상_응답은_종류와_근거_검증된_이유를_반환한다() {
        FakeLlm llm = new FakeLlm(POLICE);

        ClassifyResult result = new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.failure()).isNull();
        assertThat(result.documentType()).isEqualTo(DocumentType.INCIDENT_CONFIRMATION);
        assertThat(result.reason().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(result.reason().displayText()).isEqualTo("제목이 사건사고사실확인원이고 김우리의 피해일시가 적혀 있다");
        assertThat(result.calls()).hasSize(1);
        assertThat(result.calls().getFirst().promptVersion()).isEqualTo(ClassifyService.PROMPT_VERSION);
    }

    @Test
    void 근거가_틀린_이유는_근거_부족으로_남기고_종류는_그대로다() {
        ClassifyResult result = new ClassifyService(new FakeLlm(
                answer("INCIDENT_CONFIRMATION", "제목이 확인원이다", ev(1, "피해자 진술서")))).classify(FRAGMENTS, LABELS);

        assertThat(result.documentType()).isEqualTo(DocumentType.INCIDENT_CONFIRMATION);
        assertThat(result.reason().status()).isEqualTo(EvidenceStatus.NO_EVIDENCE);
    }

    @Test
    void 목록_밖_종류면_틀린_점을_알려_다시_요청하고_다음_답을_쓴다() {
        FakeLlm llm = new FakeLlm(answer("PASSPORT", "여권이다", ev(1, "사건사고사실확인원")), POLICE);

        ClassifyResult result = new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.failure()).isNull();
        assertThat(result.documentType()).isEqualTo(DocumentType.INCIDENT_CONFIRMATION);
        assertThat(llm.inputs).hasSize(2);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류").contains("PASSPORT");
        assertThat(result.calls()).hasSize(2);
    }

    @Test
    void 계속_목록_밖이면_형식_오류로_실패한다() {
        String wrong = answer("PASSPORT", "여권이다", ev(1, "사건사고사실확인원"));
        FakeLlm llm = new FakeLlm(wrong, wrong, wrong);

        ClassifyResult result = new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.documentType()).isNull();
        assertThat(result.reason()).isNull();
        assertThat(result.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(result.calls()).hasSize(LlmTask.FORMAT_RETRIES + 1);
    }

    @Test
    void 마스킹에_실패한_fragment는_보내지_않는다() {
        FakeLlm llm = new FakeLlm(POLICE);

        new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        assertThat(llm.inputs.getFirst()).contains("#1 ").contains("#2 ").doesNotContain("#3 ");
    }

    @Test
    void 스키마와_프롬프트에_후보_종류가_모두_있고_PRIVACY_CONSENT는_없고_서류_이름은_종류를_드러내지_않는다() {
        FakeLlm llm = new FakeLlm(POLICE);

        new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        for (DocumentType type : DocumentType.values()) {
            boolean candidate = type != DocumentType.PRIVACY_CONSENT;
            assertThat(llm.schemas.getFirst().contains("\"" + type.name() + "\"")).isEqualTo(candidate);
            assertThat(ClassifyService.SYSTEM.contains(type.name())).isEqualTo(candidate);
        }
        assertThat(llm.schemas.getFirst()).contains("\"EVIDENCE\"").doesNotContain("PRIVACY_CONSENT");
        assertThat(DocumentType.values()).hasSize(9);
        assertThat(llm.inputs.getFirst()).startsWith("## 서류: " + ClassifyService.DOCUMENT);
        assertThat(Arrays.stream(DocumentType.values()).map(Enum::name)).noneMatch(ClassifyService.DOCUMENT::contains);
    }

    @Test
    void 분류_대상은_종류가_EVIDENCE이고_담당자가_고치지_않은_서류만이다() {
        assertThat(ClassifyService.isTarget("EVIDENCE", "CUSTOMER")).isTrue();
        assertThat(ClassifyService.isTarget("RELIEF_APPLICATION", "CUSTOMER")).isFalse();
        assertThat(ClassifyService.isTarget("EVIDENCE", "EMPLOYEE")).isFalse();
    }

    @Test
    void 고객_동의서_PRIVACY_CONSENT는_후보_밖이라_답하면_형식_오류로_거른다() {
        String consent = answer("PRIVACY_CONSENT", "동의서다", ev(1, "사건사고사실확인원"));
        FakeLlm llm = new FakeLlm(consent, POLICE);

        ClassifyResult result = new ClassifyService(llm).classify(FRAGMENTS, LABELS);

        assertThat(result.documentType()).isEqualTo(DocumentType.INCIDENT_CONFIRMATION);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류").contains("PRIVACY_CONSENT");
    }

    @Test
    void 입력_버전은_프롬프트_버전과_종류_목록이_정한다() {
        assertThat(ClassifyService.inputVersion()).startsWith(ClassifyService.PROMPT_VERSION)
                .contains("RELIEF_APPLICATION").contains("EVIDENCE").doesNotContain("PRIVACY_CONSENT");
    }
}
