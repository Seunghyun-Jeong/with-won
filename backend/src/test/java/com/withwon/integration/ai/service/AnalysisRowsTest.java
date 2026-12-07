package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.timeline.TimePrecision;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.ClassifySuggestion;
import com.withwon.integration.ai.dto.DocumentCheck;
import com.withwon.integration.ai.dto.DocCheck;
import com.withwon.integration.ai.dto.DocCheckResult;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.SummaryResult;
import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.dto.TagResult;
import com.withwon.integration.ai.dto.TimelineEvent;
import com.withwon.integration.ai.service.AnalysisRows.FragmentRef;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 분석 결과를 timeline_events 행과 analysis_data JSON으로 바꾸는 순수 함수
class AnalysisRowsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 18);
    private static final LocalTime TIME = LocalTime.of(14, 32);

    @Test
    void 날짜와_시각이_있으면_분_단위다() {
        assertThat(AnalysisRows.precision(DAY, TIME)).isEqualTo(TimePrecision.MINUTE);
        assertThat(AnalysisRows.occurredAt(DAY, TIME)).isEqualTo(LocalDateTime.of(2026, 11, 18, 14, 32));
    }

    @Test
    void 날짜만_있으면_그날_0시의_일_단위다() {
        assertThat(AnalysisRows.precision(DAY, null)).isEqualTo(TimePrecision.DAY);
        assertThat(AnalysisRows.occurredAt(DAY, null)).isEqualTo(LocalDateTime.of(2026, 11, 18, 0, 0));
    }

    @Test
    void 날짜가_없으면_시각이_있어도_시각_불명이다() {
        assertThat(AnalysisRows.precision(null, TIME)).isEqualTo(TimePrecision.UNKNOWN);
        assertThat(AnalysisRows.occurredAt(null, TIME)).isNull();
        assertThat(AnalysisRows.precision(null, null)).isEqualTo(TimePrecision.UNKNOWN);
        assertThat(AnalysisRows.occurredAt(null, null)).isNull();
    }

    @Test
    void 근거의_fragment_번호를_서류_버전과_seq로_바꾼다() throws Exception {
        List<FragmentRef> table = List.of(new FragmentRef(10, 1), new FragmentRef(10, 3), new FragmentRef(12, 2));
        var event = new TimelineEvent("what", "표시", null, TIME, EvidenceStatus.NEEDS_CHECK,
                List.of(new Evidence(3L, "11.18", "11.18", true), new Evidence(null, "없는 번호", "없는 번호", false),
                        new Evidence(2L, "14:32", "14:32", false)),
                List.of("[인물9]"), List.of("300만원"));

        JsonNode data = new JsonMapper().readTree(AnalysisRows.evidenceData(event, table));

        JsonNode first = data.path("evidence").get(0);
        assertThat(first.path("evidenceVersionId").longValue()).isEqualTo(12);
        assertThat(first.path("seq").intValue()).isEqualTo(2);
        assertThat(first.path("verified").booleanValue()).isTrue();
        JsonNode second = data.path("evidence").get(1);
        assertThat(second.path("evidenceVersionId").isNull()).isTrue();
        assertThat(second.path("seq").isNull()).isTrue();
        assertThat(data.path("evidence").get(2).path("seq").intValue()).isEqualTo(3);
        assertThat(data.path("what").stringValue()).isEqualTo("what");
        assertThat(data.path("status").stringValue()).isEqualTo("NEEDS_CHECK");
        assertThat(data.path("time").stringValue()).isEqualTo("14:32");
        assertThat(data.path("unknownLabels").get(0).stringValue()).isEqualTo("[인물9]");
        assertThat(data.path("unverifiedAmounts").get(0).stringValue()).isEqualTo("300만원");
    }

    @Test
    void 날짜가_있으면_시각을_따로_남기지_않는다() throws Exception {
        var event = new TimelineEvent("what", "표시", DAY, TIME, EvidenceStatus.VERIFIED, List.of(), List.of(), List.of());

        JsonNode data = new JsonMapper().readTree(AnalysisRows.evidenceData(event, List.of()));

        assertThat(data.path("time").isNull()).isTrue();
    }

    @Test
    void 같은_종류_서류가_여럿이면_뒤에_번호를_붙인다() {
        List<String> names = AnalysisRows.documentNames(List.of("SMS", "TRANSFER", "SMS"));

        assertThat(names).containsExactly("SMS 1", "TRANSFER", "SMS 2");
    }

    @Test
    void request_data는_서류_버전_목록과_fragment_번호_매핑을_다시_읽을_수_있다() {
        List<FragmentRef> table = List.of(new FragmentRef(10, 1), new FragmentRef(12, 2));

        String json = AnalysisRows.requestData(List.of(10L, 12L), table);

        assertThat(AnalysisRows.evidenceVersionIds(json)).containsExactly(10L, 12L);
        assertThat(AnalysisRows.fragmentTable(json)).isEqualTo(table);
        assertThat(json).contains("\"fragments\":[[10,1],[12,2]]");
    }

    private static final List<FragmentRef> TABLE = List.of(new FragmentRef(10, 1), new FragmentRef(10, 3), new FragmentRef(12, 2));

    private static FindingText finding(String text, EvidenceStatus status, Evidence... evidence) {
        return new FindingText(text, "표시 " + text, status, List.of(evidence), List.of("[인물9]"), List.of("300만원"));
    }

    @Test
    void 요약_JSON의_근거는_서류_버전과_seq이고_범위_밖_번호는_null이다() throws Exception {
        var result = new SummaryResult(
                List.of(finding("문장", EvidenceStatus.VERIFIED, new Evidence(3L, "인용", "인용", true), new Evidence(9L, "없음", "없음", false))),
                List.of(finding("확인", EvidenceStatus.NEEDS_CHECK)), null, List.of());

        JsonNode data = new JsonMapper().readTree(AnalysisRows.summaryData("summary-v2", "fake-1", List.of(10L, 12L), result, TABLE));

        assertThat(data.path("type").stringValue()).isEqualTo("SUMMARY");
        assertThat(data.path("promptVersion").stringValue()).isEqualTo("summary-v2");
        assertThat(data.path("model").stringValue()).isEqualTo("fake-1");
        assertThat(data.path("evidenceVersionIds").get(1).longValue()).isEqualTo(12);
        JsonNode sentence = data.path("sentences").get(0);
        assertThat(sentence.path("text").stringValue()).isEqualTo("문장");
        assertThat(sentence.path("displayText").stringValue()).isEqualTo("표시 문장");
        assertThat(sentence.path("status").stringValue()).isEqualTo("VERIFIED");
        assertThat(sentence.path("evidence").get(0).path("evidenceVersionId").longValue()).isEqualTo(12);
        assertThat(sentence.path("evidence").get(0).path("seq").intValue()).isEqualTo(2);
        assertThat(sentence.path("evidence").get(0).path("quote").stringValue()).isEqualTo("인용");
        assertThat(sentence.path("evidence").get(0).path("verified").booleanValue()).isTrue();
        assertThat(sentence.path("evidence").get(1).path("evidenceVersionId").isNull()).isTrue();
        assertThat(sentence.path("evidence").get(1).path("seq").isNull()).isTrue();
        assertThat(sentence.path("unknownLabels").get(0).stringValue()).isEqualTo("[인물9]");
        assertThat(sentence.path("unverifiedAmounts").get(0).stringValue()).isEqualTo("300만원");
        assertThat(data.path("checks").get(0).path("status").stringValue()).isEqualTo("NEEDS_CHECK");
    }

    @Test
    void 서류_점검_JSON은_서류_이름에_맞는_서류_버전을_붙인다() throws Exception {
        var result = new DocCheckResult(List.of(
                new DocCheck("SMS 1", true, List.of(finding("빈 칸", EvidenceStatus.VERIFIED, new Evidence(1L, "q", "q", true)))),
                new DocCheck("SMS 2", false, List.of())), null, List.of());

        JsonNode data = new JsonMapper().readTree(AnalysisRows.docCheckData("doc-check-v1", "fake-1", List.of(10L, 12L),
                result, TABLE, java.util.Map.of("SMS 1", 10L, "SMS 2", 12L)));

        assertThat(data.path("type").stringValue()).isEqualTo("DOC_CHECK");
        JsonNode first = data.path("documents").get(0);
        assertThat(first.path("evidenceVersionId").longValue()).isEqualTo(10);
        assertThat(first.path("document").stringValue()).isEqualTo("SMS 1");
        assertThat(first.path("needsSupplement").booleanValue()).isTrue();
        assertThat(first.path("issues").get(0).path("evidence").get(0).path("seq").intValue()).isEqualTo(1);
        JsonNode second = data.path("documents").get(1);
        assertThat(second.path("evidenceVersionId").longValue()).isEqualTo(12);
        assertThat(second.path("needsSupplement").booleanValue()).isFalse();
        assertThat(second.path("issues")).isEmpty();
    }

    @Test
    void 서류_점검_JSON을_읽으면_서류_버전별_보완_여부와_표시_텍스트와_근거가_같다() throws Exception {
        FindingText issue = new FindingText("[피해자]의 빈 칸", "김우리의 빈 칸", EvidenceStatus.VERIFIED,
                List.of(new Evidence(2L, "빈 칸", "빈 칸", true)), List.of(), List.of());
        var result = new DocCheckResult(List.of(new DocCheck("SMS 1", true, List.of(issue)), new DocCheck("SMS 2", false, List.of())),
                null, List.of());
        String data = AnalysisRows.docCheckData("doc-check-v1", "fake-1", List.of(10L, 12L), result,
                List.of(new FragmentRef(10, 1), new FragmentRef(10, 3)), java.util.Map.of("SMS 1", 10L, "SMS 2", 12L));

        List<DocumentCheck> checks = AnalysisRows.docChecks(data);

        assertThat(checks).hasSize(2);
        assertThat(checks.get(0).evidenceVersionId()).isEqualTo(10);
        assertThat(checks.get(0).needsSupplement()).isTrue();
        assertThat(checks.get(0).issues()).hasSize(1);
        assertThat(checks.get(0).issues().get(0).text()).isEqualTo("김우리의 빈 칸");
        assertThat(checks.get(0).issues().get(0).status()).isEqualTo("VERIFIED");
        JsonNode evidence = JsonMapper.shared().readTree(checks.get(0).issues().get(0).evidence());
        assertThat(evidence.get(0).path("evidenceVersionId").longValue()).isEqualTo(10);
        assertThat(evidence.get(0).path("seq").intValue()).isEqualTo(3);
        assertThat(checks.get(1).evidenceVersionId()).isEqualTo(12);
        assertThat(checks.get(1).needsSupplement()).isFalse();
        assertThat(checks.get(1).issues()).isEmpty();
    }

    @Test
    void 서류_점검_JSON에_입력에_없는_서류_이름이_오면_예외를_던진다() {
        var result = new DocCheckResult(List.of(new DocCheck("없는 서류", false, List.of())), null, List.of());

        assertThatThrownBy(() -> AnalysisRows.docCheckData("doc-check-v1", "fake-1", List.of(10L), result, TABLE,
                java.util.Map.of("SMS", 10L))).isInstanceOf(IllegalStateException.class).hasMessageContaining("없는 서류");
    }

    @Test
    void 태깅_JSON은_넘긴_항목_코드와_펼친_태그와_못_찾은_항목을_담는다() throws Exception {
        List<CheckItem> items = CheckItems.TAG_TARGETS.subList(0, 3);
        String code = items.get(1).code();
        var result = new TagResult(List.of(new TagItem(code, items.get(1).kind(),
                finding("누르다", EvidenceStatus.VERIFIED, new Evidence(2L, "링크", "링크", true)))),
                List.of(items.get(0).code(), items.get(2).code()), null, List.of());

        JsonNode data = new JsonMapper().readTree(AnalysisRows.taggingData("tagging-v1", "fake-1", List.of(10L, 12L),
                items, result, TABLE));

        assertThat(data.path("type").stringValue()).isEqualTo("TAGGING");
        assertThat(data.path("items").valueStream().map(JsonNode::stringValue).toList())
                .containsExactly(items.get(0).code(), items.get(1).code(), items.get(2).code());
        JsonNode tag = data.path("tags").get(0);
        assertThat(tag.path("itemCode").stringValue()).isEqualTo(code);
        assertThat(tag.path("kind").stringValue()).isEqualTo(items.get(1).kind().name());
        assertThat(tag.path("status").stringValue()).isEqualTo("VERIFIED");
        assertThat(tag.path("text").stringValue()).isEqualTo("누르다");
        assertThat(tag.path("evidence").get(0).path("evidenceVersionId").longValue()).isEqualTo(10);
        assertThat(tag.path("evidence").get(0).path("seq").intValue()).isEqualTo(3);
        assertThat(data.path("notFound").valueStream().map(JsonNode::stringValue).toList())
                .containsExactly(items.get(0).code(), items.get(2).code());
    }

    @Test
    void 태깅_JSON은_quote와_maskedQuote를_둘_다_저장하고_다시_읽으면_maskedQuote를_준다() {
        CheckItem item = CheckItems.TAG_TARGETS.getFirst();
        var finding = new FindingText("[받은계좌1]로 이체", "482901-01-336417로 이체", EvidenceStatus.VERIFIED,
                List.of(new Evidence(2L, "482901-01-336417로", "[받은계좌1]로", true)), List.of(), List.of());
        var result = new TagResult(List.of(new TagItem(item.code(), item.kind(), finding)), List.of(), null, List.of());

        String data = AnalysisRows.taggingData("tagging-v1", "fake-1", List.of(10L), List.of(item), result, TABLE);

        JsonNode ev = new JsonMapper().readTree(data).path("tags").get(0).path("evidence").get(0);
        assertThat(ev.path("quote").stringValue()).isEqualTo("482901-01-336417로");
        assertThat(ev.path("maskedQuote").stringValue()).isEqualTo("[받은계좌1]로");
        assertThat(AnalysisRows.tags(data).getFirst().finding().evidence()).singleElement()
                .satisfies(e -> assertThat(e.maskedQuote()).isEqualTo("[받은계좌1]로"));
    }

    @Test
    void maskedQuote가_없는_옛_태깅_행은_그때_마스킹된_값으로_저장된_quote를_읽는다() {
        CheckItem item = CheckItems.TAG_TARGETS.getFirst();
        String old = "{\"tags\":[{\"itemCode\":\"" + item.code() + "\",\"kind\":\"" + item.kind().name()
                + "\",\"text\":\"t\",\"displayText\":\"t\",\"status\":\"VERIFIED\","
                + "\"evidence\":[{\"seq\":3,\"quote\":\"[받은계좌1]로\",\"verified\":true}]}]}";

        assertThat(AnalysisRows.tags(old).getFirst().finding().evidence()).singleElement().satisfies(e -> {
            assertThat(e.quote()).isEqualTo("[받은계좌1]로");
            assertThat(e.maskedQuote()).isEqualTo("[받은계좌1]로");
        });
    }

    @Test
    void 타임라인_JSON은_공통_필드만_있다() throws Exception {
        JsonNode data = new JsonMapper().readTree(AnalysisRows.timelineData("timeline-v3", "fake-1", List.of(10L)));

        assertThat(data.path("type").stringValue()).isEqualTo("TIMELINE");
        assertThat(data.path("evidenceVersionIds").get(0).longValue()).isEqualTo(10);
        assertThat(data.propertyNames()).containsExactlyInAnyOrder("type", "promptVersion", "model", "evidenceVersionIds");
    }

    @Test
    void 분류_결과는_종류와_이유를_저장하고_근거는_서류_버전과_seq로_바꾸며_읽어_오면_표시_텍스트를_준다() throws Exception {
        List<FragmentRef> table = List.of(new FragmentRef(10, 1), new FragmentRef(10, 3));
        FindingText reason = new FindingText("[피해자]의 확인원", "김우리의 확인원", EvidenceStatus.VERIFIED,
                List.of(new Evidence(2L, "피해일시", "피해일시", true), new Evidence(9L, "없는 번호", "없는 번호", false)), List.of(), List.of());

        String data = AnalysisRows.classifyData("classify-v1", "fake-1", 10, new ClassifyResult(DocumentType.INCIDENT_CONFIRMATION, reason,
                null, List.of()), table);

        JsonNode json = JsonMapper.shared().readTree(data);
        assertThat(json.path("type").stringValue()).isEqualTo("CLASSIFY");
        assertThat(json.path("promptVersion").stringValue()).isEqualTo("classify-v1");
        assertThat(json.path("evidenceVersionIds").get(0).longValue()).isEqualTo(10);
        assertThat(json.path("documentType").stringValue()).isEqualTo("INCIDENT_CONFIRMATION");
        assertThat(json.path("reason").path("text").stringValue()).isEqualTo("[피해자]의 확인원");
        assertThat(json.path("reason").path("evidence").get(0).path("seq").intValue()).isEqualTo(3);
        assertThat(json.path("reason").path("evidence").get(1).path("seq").isNull()).isTrue();

        ClassifySuggestion suggestion = AnalysisRows.classification(data);
        assertThat(suggestion.documentType()).isEqualTo("INCIDENT_CONFIRMATION");
        assertThat(suggestion.reason()).isEqualTo("김우리의 확인원");
        assertThat(suggestion.status()).isEqualTo("VERIFIED");
        assertThat(JsonMapper.shared().readTree(suggestion.evidence()).get(0).path("evidenceVersionId").longValue()).isEqualTo(10);
        assertThat(AnalysisRows.evidenceVersionIds(data)).containsExactly(10L);
    }
}
