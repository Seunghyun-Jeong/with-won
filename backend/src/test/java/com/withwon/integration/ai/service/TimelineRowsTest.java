package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.timeline.TimePrecision;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.TimelineEvent;
import com.withwon.integration.ai.service.TimelineRows.FragmentRef;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 타임라인 항목을 timeline_events 행으로 바꾸는 순수 함수
class TimelineRowsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 18);
    private static final LocalTime TIME = LocalTime.of(14, 32);

    @Test
    void 날짜와_시각이_있으면_분_단위다() {
        assertThat(TimelineRows.precision(DAY, TIME)).isEqualTo(TimePrecision.MINUTE);
        assertThat(TimelineRows.occurredAt(DAY, TIME)).isEqualTo(LocalDateTime.of(2026, 11, 18, 14, 32));
    }

    @Test
    void 날짜만_있으면_그날_0시의_일_단위다() {
        assertThat(TimelineRows.precision(DAY, null)).isEqualTo(TimePrecision.DAY);
        assertThat(TimelineRows.occurredAt(DAY, null)).isEqualTo(LocalDateTime.of(2026, 11, 18, 0, 0));
    }

    @Test
    void 날짜가_없으면_시각이_있어도_시각_불명이다() {
        assertThat(TimelineRows.precision(null, TIME)).isEqualTo(TimePrecision.UNKNOWN);
        assertThat(TimelineRows.occurredAt(null, TIME)).isNull();
        assertThat(TimelineRows.precision(null, null)).isEqualTo(TimePrecision.UNKNOWN);
        assertThat(TimelineRows.occurredAt(null, null)).isNull();
    }

    @Test
    void 근거의_fragment_번호를_서류_버전과_seq로_바꾼다() throws Exception {
        List<FragmentRef> table = List.of(new FragmentRef(10, 1), new FragmentRef(10, 3), new FragmentRef(12, 2));
        var event = new TimelineEvent("what", "표시", null, TIME, EvidenceStatus.NEEDS_CHECK,
                List.of(new Evidence(3L, "11.18", true), new Evidence(null, "없는 번호", false),
                        new Evidence(2L, "14:32", false)),
                List.of("[인물9]"), List.of("300만원"));

        JsonNode data = new JsonMapper().readTree(TimelineRows.evidenceData(event, table));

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

        JsonNode data = new JsonMapper().readTree(TimelineRows.evidenceData(event, List.of()));

        assertThat(data.path("time").isNull()).isTrue();
    }

    @Test
    void 같은_종류_서류가_여럿이면_뒤에_번호를_붙인다() {
        List<String> names = TimelineRows.documentNames(List.of("SMS", "TRANSFER", "SMS"));

        assertThat(names).containsExactly("SMS 1", "TRANSFER", "SMS 2");
    }

    @Test
    void request_data는_서류_버전_목록과_fragment_번호_매핑을_다시_읽을_수_있다() {
        List<FragmentRef> table = List.of(new FragmentRef(10, 1), new FragmentRef(12, 2));

        String json = TimelineRows.requestData(List.of(10L, 12L), table);

        assertThat(TimelineRows.evidenceVersionIds(json)).containsExactly(10L, 12L);
        assertThat(TimelineRows.fragmentTable(json)).isEqualTo(table);
        assertThat(json).contains("\"fragments\":[[10,1],[12,2]]");
    }
}
