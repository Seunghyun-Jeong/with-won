package com.withwon.employee.analysis.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.bank.BankSecurityEvent;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.VisibleTimeline.Visible;
import com.withwon.employee.review.service.DiscrepancyReviewService;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import java.time.LocalDateTime;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * 분석 결과 조회 응답(직원-8, 명세 EMP-05). 최상위 필드만 DTO로 만들고 data와 evidenceData는 저장된 JSON을 그대로 내보낸다. JSON 구조의 주인이 AnalysisRows라
 * DTO로 다시 정의하면 두 벌이 된다. 실패 이유는 error_code가 가리키는 JobError의 reason이고, result_data의 예외 메시지는 내부 정보라 내보내지 않는다.
 * 명세 EMP-05 필드 중 references(근거 위치)는 discrepancies[].aiEvidence와 events[].evidenceData에 이미 (서류 버전, chunkId)로
 * 들어 있어 따로 만들지 않는다. reviewStatus(사건 전체 단위)도 종류별 분석 버전이 각자 review_status를 가져(versions[].reviewStatus)
 * 하나로 합치면 정보가 줄어 만들지 않는다.
 * AI 원본과 직원 확정값을 나눠 준다. events는 지금 보이는 항목(직원이 고친 것이면 고친 값)이고 그 항목이 AI 원본에서 바뀐 것이면 aiOriginal에 AI 원본이 있다.
 * changes는 승인을 기다리는 재분석 변경안이고 discrepancies는 요약의 확인 필요 항목과 직원의 확정값이다.
 * bankSecurityEvents는 사건 고객의 모의 은행 내부 기록(직원-20)이고, verificationStatus는 지금 보이는 불일치와 타임라인 항목의
 * 근거 검증 결과(직원-9) 중 가장 나쁜 값이다(NO_EVIDENCE > NEEDS_CHECK > VERIFIED). 볼 AI 결과가 없으면 null이다.
 */
public record IncidentAnalysisResponse(List<Job> jobs, List<Version> versions, Summary summary, List<Discrepancy> discrepancies,
                                       List<Change> changes, List<BankEvent> bankSecurityEvents, List<Event> events,
                                       String verificationStatus) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Job(long jobId, JobType jobType, Long evidenceVersionId, JobStatus jobStatus, String errorCode,
                      String failureReason, int retryCount, LocalDateTime finishedAt) {
    }

    public record Version(long analysisVersionId, int versionNo, long jobId, JobType jobType, LocalDateTime createdAt,
                          boolean outdated, String reviewStatus) {
    }

    /** beforeAnalysisVersionId는 비교할 "전" 버전이다. 두 버전을 versionId 쿼리로 각각 조회해 비교한다. */
    public record Change(long changeId, JobType jobType, long jobId, Long beforeAnalysisVersionId, LocalDateTime createdAt) {
    }

    public record Discrepancy(String discrepancyId, String aiValue, String aiStatus, @JsonRawValue String aiEvidence,
                              String reviewStatus, String confirmedValue, String reason, Long resolvedBy, LocalDateTime resolvedAt) {
    }

    public record Summary(long analysisVersionId, @JsonRawValue String data) {
    }

    /** analysisVersionId는 담당자가 사건 단위로 더한 항목이면 null이다. */
    public record Event(long id, Long analysisVersionId, LocalDateTime occurredAt, String timePrecision,
                        String description, boolean excluded, @JsonRawValue String evidenceData, String sourceType,
                        Long previousEventId, String editReason, AiOriginal aiOriginal) {
    }

    public record AiOriginal(LocalDateTime occurredAt, String timePrecision, String description,
                             @JsonRawValue String evidenceData) {
    }

    public record BankEvent(long id, String eventType, LocalDateTime occurredAt, Long transactionId,
                            @JsonRawValue String eventData) {
    }

    public static IncidentAnalysisResponse from(IncidentAnalysis source, List<DiscrepancyReviewService.Discrepancy> discrepancies,
            List<BankSecurityEvent> bankSecurityEvents) {
        List<Discrepancy> discrepancyRows = discrepancies.stream().map(d -> new Discrepancy(d.discrepancyId(), d.aiValue(),
                d.aiStatus(), d.aiEvidence(), d.reviewStatus(), d.confirmedValue(), d.reason(), d.resolvedBy(),
                d.resolvedAt())).toList();
        List<Event> eventRows = source.events().stream().map(IncidentAnalysisResponse::event).toList();
        return new IncidentAnalysisResponse(
                source.jobs().stream().map(j -> job(j.job(), j.evidenceVersionId())).toList(),
                source.versions().stream().map(IncidentAnalysisResponse::version).toList(),
                source.summary() == null ? null
                        : new Summary(source.summary().version().getId(), source.summary().version().getAnalysisData()),
                discrepancyRows,
                source.changes().stream().map(c -> new Change(c.version().getId(), c.job().getJobType(), c.job().getId(),
                        c.beforeVersionId(), c.version().getCreatedAt())).toList(),
                bankSecurityEvents.stream().map(IncidentAnalysisResponse::bankEvent).toList(),
                eventRows,
                verificationStatus(discrepancyRows, eventRows));
    }

    private static BankEvent bankEvent(BankSecurityEvent source) {
        return new BankEvent(source.getId(), source.getEventType(), source.getOccurredAt(), source.getTransactionId(),
                source.getEventData());
    }

    /**
     * 지금 보이는 불일치와 AI 타임라인 항목의 근거 검증 결과(직원-9) 중 가장 나쁜 값. 담당자가 더한 타임라인 항목(sourceType EMPLOYEE)은
     * 자기가 쓴 내용이라 검증 결과가 없어 뺀다. 볼 것이 하나도 없으면 아직 AI 결과가 없다는 뜻이라 null이다.
     */
    private static String verificationStatus(List<Discrepancy> discrepancies, List<Event> events) {
        EvidenceStatus worst = null;
        for (Discrepancy d : discrepancies) {
            worst = worse(worst, parseStatus(d.aiStatus()));
        }
        for (Event e : events) {
            if (TimelineEvent.SOURCE_AI.equals(e.sourceType())) {
                worst = worse(worst, eventStatus(e.evidenceData()));
            }
        }
        return worst == null ? null : worst.name();
    }

    // AI가 쓴 evidenceData는 AnalysisRows.evidenceData()가 항상 status를 넣는다.
    private static EvidenceStatus eventStatus(String evidenceDataJson) {
        return evidenceDataJson == null ? null : parseStatus(JSON.readTree(evidenceDataJson).path("status").stringValue());
    }

    private static EvidenceStatus parseStatus(String name) {
        return name == null ? null : EvidenceStatus.valueOf(name);
    }

    private static EvidenceStatus worse(EvidenceStatus current, EvidenceStatus candidate) {
        if (candidate == null) {
            return current;
        }
        if (current == null) {
            return candidate;
        }
        return rank(candidate) > rank(current) ? candidate : current;
    }

    /** NO_EVIDENCE가 제일 나쁘다. */
    private static int rank(EvidenceStatus status) {
        return switch (status) {
            case VERIFIED -> 0;
            case NEEDS_CHECK -> 1;
            case NO_EVIDENCE -> 2;
        };
    }

    private static Version version(IncidentAnalysis.Version source) {
        var version = source.version();
        return new Version(version.getId(), version.getVersionNo(), source.job().getId(), source.job().getJobType(),
                version.getCreatedAt(), source.outdated(), version.getReviewStatus());
    }

    private static Event event(Visible visible) {
        TimelineEvent e = visible.event();
        TimelineEvent original = visible.aiOriginal();
        return new Event(e.getId(), e.getAnalysisVersionId(), e.getOccurredAt(), e.getTimePrecision().name(),
                e.getDescription(), e.isExcluded(), e.getEvidenceData(), e.getSourceType(), e.getPreviousEventId(),
                e.getEditReason(), original == null ? null : new AiOriginal(original.getOccurredAt(),
                        original.getTimePrecision().name(), original.getDescription(), original.getEvidenceData()));
    }

    // 일시적 실패로 대기가 된 작업에도 앞 시도의 error_code가 남아 있어 상태와 상관없이 실패 사유를 내려준다.
    private static Job job(AiJob job, Long evidenceVersionId) {
        return new Job(job.getId(), job.getJobType(), evidenceVersionId, job.getStatus(), job.getErrorCode(),
                JobError.reasonOf(job.getErrorCode()), job.getRetryCount(), job.getFinishedAt());
    }
}
