package com.withwon.employee.analysis.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.VisibleTimeline.Visible;
import com.withwon.employee.review.service.DiscrepancyReviewService;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 분석 결과 조회 응답(직원-8, 명세 EMP-05). 최상위 필드만 DTO로 만들고 data와 evidenceData는 저장된 JSON을 그대로 내보낸다. JSON 구조의 주인이 AnalysisRows라
 * DTO로 다시 정의하면 두 벌이 된다. 실패 이유는 error_code가 가리키는 JobError의 reason이고, result_data의 예외 메시지는 내부 정보라 내보내지 않는다.
 * 명세 EMP-05 필드 중 아직 기능이 없는 것(references, verificationStatus, bankSecurityEvents, reviewStatus)은 해당 기능을 만들 때 더한다.
 * AI 원본과 직원 확정값을 나눠 준다. events는 지금 보이는 항목(직원이 고친 것이면 고친 값)이고 그 항목이 AI 원본에서 바뀐 것이면 aiOriginal에 AI 원본이 있다.
 * changes는 승인을 기다리는 재분석 변경안이고 discrepancies는 요약의 확인 필요 항목과 직원의 확정값이다.
 */
public record IncidentAnalysisResponse(List<Job> jobs, List<Version> versions, Summary summary, List<Discrepancy> discrepancies,
                                       List<Change> changes, List<Event> events) {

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

    public static IncidentAnalysisResponse from(IncidentAnalysis source, List<DiscrepancyReviewService.Discrepancy> discrepancies) {
        return new IncidentAnalysisResponse(
                source.jobs().stream().map(j -> job(j.job(), j.evidenceVersionId())).toList(),
                source.versions().stream().map(IncidentAnalysisResponse::version).toList(),
                source.summary() == null ? null
                        : new Summary(source.summary().version().getId(), source.summary().version().getAnalysisData()),
                discrepancies.stream().map(d -> new Discrepancy(d.discrepancyId(), d.aiValue(), d.aiStatus(), d.aiEvidence(),
                        d.reviewStatus(), d.confirmedValue(), d.reason(), d.resolvedBy(), d.resolvedAt())).toList(),
                source.changes().stream().map(c -> new Change(c.version().getId(), c.job().getJobType(), c.job().getId(),
                        c.beforeVersionId(), c.version().getCreatedAt())).toList(),
                source.events().stream().map(IncidentAnalysisResponse::event).toList());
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
