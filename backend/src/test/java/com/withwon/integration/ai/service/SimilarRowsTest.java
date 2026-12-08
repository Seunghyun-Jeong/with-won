package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.JobType;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.dto.SimilarResult.Pick;
import com.withwon.integration.ai.dto.SimilarResult.SentenceRef;
import com.withwon.integration.ai.dto.StoredSimilarPick;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 비슷한 사례 AI 고르기(SIMILAR)의 저장 모양과 입력 읽기, 다른 분석 목록에 섞이지 않는지
class SimilarRowsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SimilarInputs INPUTS = new SimilarInputs(new SimilarInput(1, 10, 11, 12L, null, null),
            List.of("EX_CARD", "FT_NO_LOCK"),
            List.of(new SimilarInput(2, 20, 21, null, 22L, 80), new SimilarInput(3, 30, 31, 33L, 32L, 70)));

    @Test
    void SIMILAR는_분석_넷과_재분석_대상에_들어가지_않는다() {
        assertThat(JobType.ANALYSIS_TYPES).doesNotContain(JobType.SIMILAR);
        assertThat(JobType.REANALYSIS_TYPES).doesNotContain(JobType.SIMILAR);
        assertThat(AnalysisQueryService.RESULT_TYPES).doesNotContain(JobType.SIMILAR);
    }

    @Test
    void 작업_입력은_저장하고_그대로_읽는다() {
        String data = AnalysisRows.similarRequestData(INPUTS);

        assertThat(AnalysisRows.similarInputs(data)).isEqualTo(INPUTS);
        assertThat(JSON.readTree(data).path("current").path("decisionId").isNull()).isTrue();
        assertThat(JSON.readTree(data).path("candidates").get(0).path("fraudTypeVersionId").isNull()).isTrue();
    }

    @Test
    void 결과는_후보_번호와_점수_고른_사례를_저장하고_근거를_사건_구분과_문장_번호로_저장한다() {
        FindingText reason = new FindingText("둘 다 이체를 했다", "둘 다 이체를 했다", EvidenceStatus.NEEDS_CHECK,
                List.of(new Evidence(1L, "300만원을 이체했다", "300만원을 이체했다", true), new Evidence(9L, "없는 조각", "없는 조각", false),
                        new Evidence(null, "조각 번호 없음", "조각 번호 없음", false)),
                List.of(), List.of("800만원"));
        FindingText difference = new FindingText("후보는 앱을 깔았다", "후보는 앱을 깔았다", EvidenceStatus.VERIFIED,
                List.of(new Evidence(2L, "앱을 깔았다", "앱을 깔았다", true)), List.of(), List.of());
        SimilarResult result = new SimilarResult(List.of(new Pick(2, true, reason, List.of(difference))),
                List.of(new SentenceRef(0, 2), new SentenceRef(2, 1)), null, List.of());

        JsonNode data = JSON.readTree(AnalysisRows.similarData("similar-v2", "m1", INPUTS, result));

        assertThat(data.path("type").stringValue()).isEqualTo("SIMILAR");
        assertThat(data.path("promptVersion").stringValue()).isEqualTo("similar-v2");
        assertThat(data.path("inputs").path("currentItemCodes").get(0).stringValue()).isEqualTo("EX_CARD");
        assertThat(data.path("candidates")).hasSize(2);
        assertThat(data.path("candidates").get(1).path("caseNo").intValue()).isEqualTo(2);
        assertThat(data.path("candidates").get(1).path("incidentId").longValue()).isEqualTo(3);
        assertThat(data.path("candidates").get(1).path("score").intValue()).isEqualTo(70);
        JsonNode pick = data.path("picks").get(0);
        assertThat(pick.path("caseNo").intValue()).isEqualTo(2);
        assertThat(pick.path("incidentId").longValue()).isEqualTo(3);
        assertThat(pick.path("contrast").booleanValue()).isTrue();
        // 결정 값과 배상 비율은 저장하지 않는다.
        assertThat(pick.has("decision")).isFalse();
        assertThat(pick.has("rate")).isFalse();
        JsonNode saved = pick.path("reason");
        assertThat(saved.path("status").stringValue()).isEqualTo("NEEDS_CHECK");
        assertThat(saved.path("unverifiedAmounts").get(0).stringValue()).isEqualTo("800만원");
        JsonNode evidence = saved.path("evidence");
        assertThat(evidence.get(0).path("caseNo").intValue()).isZero();
        assertThat(evidence.get(0).path("sentenceNo").intValue()).isEqualTo(2);
        assertThat(evidence.get(0).path("quote").stringValue()).isEqualTo("300만원을 이체했다");
        assertThat(evidence.get(0).path("verified").booleanValue()).isTrue();
        assertThat(evidence.get(0).path("evidenceVersionId").isNull()).isTrue();
        assertThat(evidence.get(1).path("caseNo").isNull()).isTrue();
        assertThat(evidence.get(2).path("caseNo").isNull()).isTrue();
        assertThat(pick.path("differences").get(0).path("evidence").get(0).path("caseNo").intValue()).isEqualTo(2);
    }

    @Test
    void 저장한_고른_사례는_입력의_같은_번호_후보에서_결정_id를_가져와_되읽는다() {
        FindingText reason = new FindingText("이유", "이유", EvidenceStatus.VERIFIED, List.of(), List.of(), List.of());
        SimilarResult result = new SimilarResult(List.of(new Pick(2, true, reason, List.of()), new Pick(1, false, reason, List.of())),
                List.of(), null, List.of());

        var picks = AnalysisRows.similarPicks(AnalysisRows.similarData("similar-v2", "m1", INPUTS, result));

        assertThat(picks).extracting(StoredSimilarPick::caseNo).containsExactly(2, 1);
        assertThat(picks).extracting(StoredSimilarPick::incidentId).containsExactly(3L, 2L);
        assertThat(picks).extracting(StoredSimilarPick::decisionId).containsExactly(32L, 22L);
        assertThat(picks.getFirst().contrast()).isTrue();
        assertThat(JSON.readTree(picks.getFirst().reason()).path("displayText").stringValue()).isEqualTo("이유");
        assertThat(JSON.readTree(picks.getFirst().differences()).isArray()).isTrue();
    }

    @Test
    void 태그_코드는_근거를_확인하지_못한_태그를_뺀_서로_다른_코드다() {
        String tagging = """
                {"type":"TAGGING","tags":[
                  {"itemCode":"FT_NO_LOCK","status":"VERIFIED"},
                  {"itemCode":"FT_NO_LOCK","status":"NEEDS_CHECK"},
                  {"itemCode":"EX_FAMILY","status":"NO_EVIDENCE"}]}""";

        assertThat(AnalysisRows.tagCodes(tagging)).containsExactly("FT_NO_LOCK");
    }

    @Test
    void 요약_문장은_가명_라벨이_든_글_그대로_읽는다() {
        String summary = """
                {"type":"SUMMARY","sentences":[{"text":"[피해자]가 전화를 받았다","displayText":"김우리가 전화를 받았다"}]}""";

        assertThat(AnalysisRows.summaryTexts(summary)).containsExactly("[피해자]가 전화를 받았다");
    }
}
