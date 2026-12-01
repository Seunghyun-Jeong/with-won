package com.withwon.domain.timeline;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.timeline.VisibleTimeline.Visible;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class VisibleTimelineTest {

    private static final LocalDateTime D1 = LocalDateTime.of(2026, 11, 18, 0, 0);
    private static final LocalDateTime T1 = LocalDateTime.of(2026, 11, 18, 14, 0);
    private static final LocalDateTime T2 = LocalDateTime.of(2026, 11, 18, 15, 0);
    private static final LocalDateTime T3 = LocalDateTime.of(2026, 11, 18, 16, 0);

    private static <T extends TimelineEvent> T withId(T row, long id) {
        ReflectionTestUtils.setField(row, "id", id);
        return row;
    }

    private static TimelineEvent ai(long id, LocalDateTime at, String what) {
        TimePrecision precision = at == null ? TimePrecision.UNKNOWN : TimePrecision.MINUTE;
        return withId(new TimelineEvent(1L, 10L, at, precision, what, "{}"), id);
    }

    private static TimelineEvent added(long id, LocalDateTime at, String what) {
        TimePrecision precision = at == null ? TimePrecision.UNKNOWN : TimePrecision.MINUTE;
        return withId(TimelineEvent.employeeAdded(1L, at, precision, what, "{\"evidence\":[]}", 7L, "전화로 들음"), id);
    }

    private static TimelineEvent edited(long id, TimelineEvent previous, LocalDateTime at, String what) {
        TimePrecision precision = at == null ? TimePrecision.UNKNOWN : TimePrecision.MINUTE;
        return withId(TimelineEvent.employeeEdited(previous, at, precision, what, "{\"evidence\":[]}", 7L, "시각 정정"), id);
    }

    private static List<String> descriptions(List<Visible> visible) {
        return visible.stream().map(v -> v.event().getDescription()).toList();
    }

    @Test
    void 고쳐진_옛_행은_빠지고_체인_끝_행만_보인다() {
        TimelineEvent first = ai(1, T1, "AI 항목");
        TimelineEvent second = edited(2, first, T1, "고친 항목");
        TimelineEvent third = edited(3, second, T1, "다시 고친 항목");

        List<Visible> visible = VisibleTimeline.of(List.of(first, second, third));

        assertThat(descriptions(visible)).containsExactly("다시 고친 항목");
    }

    @Test
    void AI_원본은_체인_첫_행이_AI이고_끝_행과_다를_때만_준다() {
        TimelineEvent plain = ai(1, T1, "그대로");
        TimelineEvent original = ai(2, T2, "AI 원본");
        TimelineEvent fixed = edited(3, original, T3, "고침");
        TimelineEvent mine = added(4, T3, "직원 추가");
        TimelineEvent mineFixed = edited(5, mine, T3, "직원 추가를 고침");

        List<Visible> visible = VisibleTimeline.of(List.of(plain, original, fixed, mine, mineFixed));

        assertThat(visible).extracting(v -> v.event().getDescription()).containsExactly("그대로", "고침", "직원 추가를 고침");
        assertThat(visible.get(0).aiOriginal()).isNull();
        assertThat(visible.get(1).aiOriginal()).isSameAs(original);
        assertThat(visible.get(2).aiOriginal()).isNull();
    }

    @Test
    void 시각을_앞으로_옮긴_항목은_옮긴_자리에_정렬된다() {
        TimelineEvent a = ai(1, T1, "가");
        TimelineEvent b = ai(2, T2, "나");
        TimelineEvent c = ai(3, T3, "다");
        TimelineEvent moved = edited(4, c, LocalDateTime.of(2026, 11, 18, 13, 0), "다를 앞으로");

        assertThat(descriptions(VisibleTimeline.of(List.of(a, b, c, moved)))).containsExactly("다를 앞으로", "가", "나");
    }

    @Test
    void 시각을_모르는_AI_항목은_앞_AI_항목의_시각을_빌려_그_뒤에_온다() {
        TimelineEvent a = ai(1, T1, "가");
        TimelineEvent unknown = ai(2, null, "시각 모름");
        TimelineEvent c = ai(3, T3, "다");

        assertThat(descriptions(VisibleTimeline.of(List.of(c, unknown, a)))).containsExactly("가", "시각 모름", "다");
    }

    @Test
    void 맨_앞의_시각을_모르는_AI_항목은_맨_앞에_온다() {
        TimelineEvent unknown = ai(1, null, "시각 모름");
        TimelineEvent a = ai(2, T1, "가");

        assertThat(descriptions(VisibleTimeline.of(List.of(a, unknown)))).containsExactly("시각 모름", "가");
    }

    @Test
    void 직원이_시각_없이_고친_AI_항목은_AI_체인_첫_행의_시각으로_정렬된다() {
        TimelineEvent a = ai(1, T1, "가");
        TimelineEvent b = ai(2, T2, "나");
        TimelineEvent bNoTime = edited(3, b, null, "나를 시각 없이 고침");
        TimelineEvent c = ai(4, T3, "다");

        assertThat(descriptions(VisibleTimeline.of(List.of(a, b, bNoTime, c)))).containsExactly("가", "나를 시각 없이 고침", "다");
    }

    @Test
    void 같은_시각이면_AI_항목이_먼저이고_그_다음이_직원이_추가한_항목이다() {
        TimelineEvent mine = added(1, T2, "직원 추가");
        TimelineEvent a = ai(2, T2, "AI");

        assertThat(descriptions(VisibleTimeline.of(List.of(mine, a)))).containsExactly("AI", "직원 추가");
    }

    @Test
    void 시각_없이_추가한_직원_항목은_맨_뒤에_id_순으로_온다() {
        TimelineEvent noTime1 = added(1, null, "시각 없음 1");
        TimelineEvent a = ai(2, T1, "가");
        TimelineEvent noTime2 = added(3, null, "시각 없음 2");
        TimelineEvent timed = added(4, T3, "시각 있음");

        assertThat(descriptions(VisibleTimeline.of(List.of(noTime1, a, noTime2, timed))))
                .containsExactly("가", "시각 있음", "시각 없음 1", "시각 없음 2");
    }

    @Test
    void 제외한_항목도_excluded로_목록에_남는다() {
        TimelineEvent a = ai(1, T1, "가");
        TimelineEvent excluded = withId(TimelineEvent.employeeExcluded(a, 7L, "사실 아님"), 2);

        List<Visible> visible = VisibleTimeline.of(List.of(a, excluded));

        assertThat(visible).hasSize(1);
        assertThat(visible.get(0).event().isExcluded()).isTrue();
        assertThat(visible.get(0).aiOriginal()).isSameAs(a);
    }
}
