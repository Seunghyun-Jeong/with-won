package com.withwon.employee.review.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.timeline.TimePrecision;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.domain.timeline.VisibleTimeline;
import com.withwon.employee.review.controller.TimelinePayload;
import com.withwon.employee.review.controller.TimelinePayload.EventInput;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.EvidenceRefService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 타임라인 항목을 추가, 수정, 제외하고 근거와 사유를 남긴다(직원-19, EMP-09 TIMELINE). AI 행은 고치지 않고 새 행을 더해 이전 행을 가리킨다(TimelineEvent 주석).
 * 수정과 제외는 지금 보이는 항목(반영된 타임라인 결과의 체인 끝 행이거나 사건 단위로 더한 행)에만 한다. 대기 중이거나 무시한 결과의 행이나
 * 이미 고쳐진 옛 행은 409이다. 제외한 항목을 다시 수정하면 되살아난다(새 행의 excluded가 false). 사유는 세 동작 모두 필수이고 근거는 없어도 된다.
 */
@Service
public class TimelineReviewService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String STATUS_CONFIRMED = "CONFIRMED";
    private static final String STATUS_EXCLUDED = "EXCLUDED";

    public enum Action {
        ADD, UPDATE, EXCLUDE
    }

    private final AnalysisQueryService queries;
    private final TimelineEventRepository events;
    private final EvidenceRefService evidenceRefs;

    public TimelineReviewService(AnalysisQueryService queries, TimelineEventRepository events, EvidenceRefService evidenceRefs) {
        this.queries = queries;
        this.events = events;
        this.evidenceRefs = evidenceRefs;
    }

    public ReviewResult review(long employeeId, long incidentId, String action, TimelinePayload payload, String reason) {
        Action type = ReviewInput.action(Action.class, action);
        ReviewInput.requireReason(reason);
        return switch (type) {
            case ADD -> {
                EventInput input = requireEvent(payload);
                yield saved(TimelineEvent.employeeAdded(incidentId, occurredAt(input), input.timePrecision(),
                        input.description(), evidenceData(incidentId, input), employeeId, reason), STATUS_CONFIRMED);
            }
            case UPDATE -> {
                EventInput input = requireEvent(payload);
                TimelineEvent target = visibleTarget(incidentId, payload);
                yield saved(TimelineEvent.employeeEdited(target, occurredAt(input), input.timePrecision(), input.description(),
                        evidenceData(incidentId, input), employeeId, reason), STATUS_CONFIRMED);
            }
            case EXCLUDE -> {
                TimelineEvent target = visibleTarget(incidentId, payload);
                if (target.isExcluded()) {
                    throw new ReviewStateConflictException("이미 제외한 항목입니다: " + target.getId());
                }
                yield saved(TimelineEvent.employeeExcluded(target, employeeId, reason), STATUS_EXCLUDED);
            }
        };
    }

    private ReviewResult saved(TimelineEvent row, String status) {
        return new ReviewResult(String.valueOf(events.save(row).getId()), status);
    }

    private static EventInput requireEvent(TimelinePayload payload) {
        if (payload.event() == null) {
            throw new ReviewRequestInvalidException("타임라인 항목 내용(event)이 필요합니다.");
        }
        EventInput input = payload.event();
        boolean unknown = input.timePrecision() == TimePrecision.UNKNOWN;
        if (unknown && input.occurredAt() != null) {
            throw new ReviewRequestInvalidException("시각을 모르는 항목(UNKNOWN)에는 occurredAt을 넣을 수 없습니다.");
        }
        if (!unknown && input.occurredAt() == null) {
            throw new ReviewRequestInvalidException("정밀도 " + input.timePrecision() + " 항목에는 occurredAt이 필요합니다.");
        }
        return input;
    }

    /**
     * 날짜만 아는 항목(DAY)은 그날 0시로 저장한다(AI 항목과 같은 규칙, TimePrecision).
     * 시각만 아는 항목(TIME)은 클라이언트가 보낸 날짜를 버리고 TIME_ONLY_DATE로 고정해, 날짜 자리에 임의 값이 남지 않게 한다.
     */
    private static java.time.LocalDateTime occurredAt(EventInput input) {
        return switch (input.timePrecision()) {
            case DAY -> input.occurredAt().toLocalDate().atStartOfDay();
            case TIME -> TimePrecision.TIME_ONLY_DATE.atTime(input.occurredAt().toLocalTime().withSecond(0).withNano(0));
            default -> input.occurredAt();
        };
    }

    private String evidenceData(long incidentId, EventInput input) {
        return JSON.writeValueAsString(Map.of("evidence", evidenceRefs.confirm(incidentId, input.evidence())));
    }

    /** 수정, 제외할 대상 행. 지금 보이는 행이 아니면 이유에 따라 404 또는 409이다. */
    private TimelineEvent visibleTarget(long incidentId, TimelinePayload payload) {
        Long eventId = payload.eventId();
        if (eventId == null) {
            throw new ReviewRequestInvalidException("대상 항목(eventId)이 필요합니다.");
        }
        AiAnalysisVersion applied = queries.reflection(incidentId, JobType.TIMELINE).applied();
        List<TimelineEvent> shown = events.findShownRows(applied == null ? null : applied.getId(), incidentId);
        TimelineEvent visible = VisibleTimeline.of(shown).stream().map(VisibleTimeline.Visible::event)
                .filter(e -> e.getId().equals(eventId)).findFirst().orElse(null);
        if (visible != null) {
            return visible;
        }
        if (shown.stream().anyMatch(e -> e.getId().equals(eventId))) {
            throw new ReviewStateConflictException("이미 고쳐진 항목입니다. 가장 최근 항목을 고쳐 주세요: " + eventId);
        }
        events.findById(eventId).filter(e -> e.getIncidentId().equals(incidentId))
                .orElseThrow(() -> new ReviewTargetNotFoundException("이 사건의 타임라인 항목이 아닙니다: " + eventId));
        throw new ReviewStateConflictException("반영된 타임라인 결과의 항목이 아닙니다: " + eventId);
    }
}
