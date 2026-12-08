package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// READ가 성공한 서류 버전에 분류 작업(CLASSIFY)을 만들지 정하는 규칙. DB 없이 본다.
class ClassifyJobRuleTest {

    private static final List<String> MASKED = List.of("사건사고사실확인원", "피해일시 2026. 11. 16.");

    @Test
    void 종류가_EVIDENCE이고_고객이_올린_서류는_만든다() {
        assertThat(AiJobService.needsClassify("EVIDENCE", "CUSTOMER", MASKED)).isTrue();
    }

    @Test
    void 업로드_때_종류가_정해진_서류는_만들지_않는다() {
        assertThat(AiJobService.needsClassify("RELIEF_APPLICATION", "CUSTOMER", MASKED)).isFalse();
        assertThat(AiJobService.needsClassify("ID_CARD", "CUSTOMER", MASKED)).isFalse();
    }

    @Test
    void 담당자가_종류를_정한_서류는_EVIDENCE여도_만들지_않는다() {
        assertThat(AiJobService.needsClassify("EVIDENCE", "EMPLOYEE", MASKED)).isFalse();
    }

    @Test
    void 마스킹된_줄이_하나도_없으면_만들지_않고_하나라도_있으면_만든다() {
        assertThat(AiJobService.needsClassify("EVIDENCE", "CUSTOMER", Arrays.asList(null, null))).isFalse();
        assertThat(AiJobService.needsClassify("EVIDENCE", "CUSTOMER", Arrays.asList(null, "피해일시"))).isTrue();
    }
}
