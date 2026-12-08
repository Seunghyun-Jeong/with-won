package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.version;
import static com.withwon.employee.review.service.ReviewTestFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.timeline.TimePrecision;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.employee.review.controller.TimelinePayload;
import com.withwon.employee.review.controller.TimelinePayload.EventInput;
import com.withwon.integration.ai.dto.EvidenceRef;
import com.withwon.integration.ai.dto.EvidenceReference;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Reflection;
import com.withwon.integration.ai.service.EvidenceRefService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TimelineReviewServiceTest {

    private static final long INCIDENT = 1L;
    private static final long APPLIED = 10L;
    private static final LocalDateTime T1 = LocalDateTime.of(2026, 11, 18, 14, 0);
    private static final LocalDateTime T2 = LocalDateTime.of(2026, 11, 18, 15, 0);

    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final TimelineEventRepository events = mock(TimelineEventRepository.class);
    private final EvidenceRefService evidenceRefs = mock(EvidenceRefService.class);
    private final TimelineReviewService service = new TimelineReviewService(queries, events, evidenceRefs);
    private final List<TimelineEvent> table = new ArrayList<>();
    private final List<EvidenceReference> refs = List.of(new EvidenceReference(11L, 2));

    @BeforeEach
    void rows() {
        AiAnalysisVersion applied = version(APPLIED, 100, "APPROVED");
        when(queries.reflection(INCIDENT, com.withwon.domain.ai.JobType.TIMELINE)).thenReturn(new Reflection(applied, List.of()));
        when(events.findShownRows(APPLIED, INCIDENT)).thenAnswer(call -> List.copyOf(table));
        when(events.findById(anyLong())).thenAnswer(call -> table.stream().filter(e -> e.getId().equals(call.getArgument(0))).findFirst());
        when(events.save(any(TimelineEvent.class))).thenAnswer(call -> {
            TimelineEvent row = call.getArgument(0);
            withId(row, 100L + table.size());
            table.add(row);
            return row;
        });
        when(evidenceRefs.confirm(INCIDENT, refs)).thenReturn(List.of(new EvidenceRef(11L, 2, null, null, true)));
    }

    private TimelineEvent aiRow(long id, LocalDateTime at, long versionId) {
        TimelineEvent row = withId(new TimelineEvent(INCIDENT, versionId, at, TimePrecision.MINUTE, "AI " + id, "{\"what\":\"x\"}"), id);
        table.add(row);
        return row;
    }

    private static EventInput input(LocalDateTime at, TimePrecision precision, String description) {
        return new EventInput(at, precision, description, List.of(new EvidenceReference(11L, 2)));
    }

    private ReviewResult add(EventInput event, String reason) {
        return service.review(7, INCIDENT, "ADD", new TimelinePayload(null, event), reason);
    }

    @Test
    void 추가하면_직원_행이_사건_단위로_저장되고_근거와_사유가_남는다() {
        ReviewResult result = add(input(T1, TimePrecision.MINUTE, "전화로 들은 사실"), "전화 통화 내용");

        TimelineEvent saved = table.get(0);
        assertThat(result).isEqualTo(new ReviewResult(String.valueOf(saved.getId()), "CONFIRMED"));
        assertThat(saved.getSourceType()).isEqualTo("EMPLOYEE");
        assertThat(saved.getAnalysisVersionId()).isNull();
        assertThat(saved.getPreviousEventId()).isNull();
        assertThat(saved.getEditedBy()).isEqualTo(7L);
        assertThat(saved.getEditReason()).isEqualTo("전화 통화 내용");
        assertThat(saved.getOccurredAt()).isEqualTo(T1);
        assertThat(saved.getEvidenceData()).isEqualTo("{\"evidence\":[{\"evidenceVersionId\":11,\"seq\":2,\"quote\":null,\"maskedQuote\":null,\"verified\":true}]}");
    }

    @Test
    void 날짜만_아는_항목은_그날_0시로_저장하고_시각을_모르면_null로_저장한다() {
        add(input(T1, TimePrecision.DAY, "날짜만"), "사유");
        add(new EventInput(null, TimePrecision.UNKNOWN, "시각 모름", List.of()), "사유");

        assertThat(table.get(0).getOccurredAt()).isEqualTo(LocalDateTime.of(2026, 11, 18, 0, 0));
        assertThat(table.get(1).getOccurredAt()).isNull();
        assertThat(table.get(1).getEvidenceData()).isEqualTo("{\"evidence\":[]}");
    }

    @Test
    void 시각만_아는_항목은_보낸_날짜를_버리고_고정_날짜에_시각만_저장한다() {
        add(input(LocalDateTime.of(2026, 11, 18, 14, 22, 37), TimePrecision.TIME, "시각만"), "사유");

        assertThat(table.get(0).getTimePrecision()).isEqualTo(TimePrecision.TIME);
        assertThat(table.get(0).getOccurredAt()).isEqualTo(TimePrecision.TIME_ONLY_DATE.atTime(14, 22));
    }

    @Test
    void 수정하면_AI_원본_행은_그대로_두고_새_행이_이전_행을_가리킨다() {
        TimelineEvent original = aiRow(1, T1, APPLIED);

        ReviewResult result = service.review(7, INCIDENT, "UPDATE", new TimelinePayload(1L, input(T2, TimePrecision.MINUTE, "고친 설명")), "시각 정정");

        TimelineEvent saved = table.get(1);
        assertThat(result.targetId()).isEqualTo(String.valueOf(saved.getId()));
        assertThat(saved.getPreviousEventId()).isEqualTo(1L);
        assertThat(saved.getAnalysisVersionId()).isEqualTo(APPLIED);
        assertThat(saved.getSourceType()).isEqualTo("EMPLOYEE");
        assertThat(saved.getDescription()).isEqualTo("고친 설명");
        assertThat(saved.getOccurredAt()).isEqualTo(T2);
        assertThat(saved.isExcluded()).isFalse();
        assertThat(original.getDescription()).isEqualTo("AI 1");
        assertThat(original.getOccurredAt()).isEqualTo(T1);
        assertThat(original.getSourceType()).isEqualTo("AI");
    }

    @Test
    void 제외하면_내용을_복사한_새_행이_excluded_true로_저장된다() {
        aiRow(1, T1, APPLIED);

        service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(1L, null), "사실이 아님");

        TimelineEvent saved = table.get(1);
        assertThat(saved.isExcluded()).isTrue();
        assertThat(saved.getPreviousEventId()).isEqualTo(1L);
        assertThat(saved.getDescription()).isEqualTo("AI 1");
        assertThat(saved.getEvidenceData()).isEqualTo("{\"what\":\"x\"}");
        assertThat(saved.getEditReason()).isEqualTo("사실이 아님");
        assertThat(saved.getEditedBy()).isEqualTo(7L);
    }

    @Test
    void 이미_고쳐진_옛_행을_다시_수정하거나_제외하면_409다() {
        aiRow(1, T1, APPLIED);
        service.review(7, INCIDENT, "UPDATE", new TimelinePayload(1L, input(T2, TimePrecision.MINUTE, "고침")), "사유");

        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new TimelinePayload(1L, input(T2, TimePrecision.MINUTE, "또")), "사유"))
                .isInstanceOf(ReviewStateConflictException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(1L, null), "사유"))
                .isInstanceOf(ReviewStateConflictException.class);
        assertThat(table).hasSize(2);
    }

    @Test
    void 반영되지_않은_버전의_행은_409이고_다른_사건의_행이나_없는_행은_404다() {
        // 대기 중이거나 무시한 버전의 행은 findShownRows에 나오지 않는다.
        TimelineEvent pendingRow = withId(new TimelineEvent(INCIDENT, 20L, T1, TimePrecision.MINUTE, "대기 중", "{}"), 50);
        when(events.findById(50L)).thenReturn(Optional.of(pendingRow));
        TimelineEvent otherIncident = withId(new TimelineEvent(2L, 30L, T1, TimePrecision.MINUTE, "다른 사건", "{}"), 60);
        when(events.findById(60L)).thenReturn(Optional.of(otherIncident));

        assertThatThrownBy(() -> service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(50L, null), "사유"))
                .isInstanceOf(ReviewStateConflictException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(60L, null), "사유"))
                .isInstanceOf(ReviewTargetNotFoundException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(999L, null), "사유"))
                .isInstanceOf(ReviewTargetNotFoundException.class);
    }

    @Test
    void 사유가_없거나_입력이_동작에_맞지_않으면_400이다() {
        aiRow(1, T1, APPLIED);
        List<Runnable> invalid = List.of(
                () -> add(input(T1, TimePrecision.MINUTE, "설명"), " "),
                () -> add(null, "사유"),
                () -> add(input(null, TimePrecision.MINUTE, "시각 필요"), "사유"),
                () -> add(input(null, TimePrecision.DAY, "날짜 필요"), "사유"),
                () -> add(input(T1, TimePrecision.UNKNOWN, "시각 없어야 함"), "사유"),
                () -> service.review(7, INCIDENT, "UPDATE", new TimelinePayload(null, input(T1, TimePrecision.MINUTE, "대상 없음")), "사유"),
                () -> service.review(7, INCIDENT, "UPDATE", new TimelinePayload(1L, null), "사유"),
                () -> service.review(7, INCIDENT, "EXCLUDE", new TimelinePayload(null, null), "사유"),
                () -> service.review(7, INCIDENT, "DELETE", new TimelinePayload(1L, null), "사유"));
        for (Runnable call : invalid) {
            assertThatThrownBy(call::run).isInstanceOf(ReviewRequestInvalidException.class);
        }
        assertThat(table).hasSize(1);
    }
}
