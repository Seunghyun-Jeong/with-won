package com.withwon.employee.analysis.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 분석 결과 조회 응답(직원-8, 명세 EMP-05). 최상위 필드만 DTO로 만들고 data와 evidenceData는 저장된 JSON을 그대로 내보낸다. JSON 구조의 주인이 AnalysisRows라
 * DTO로 다시 정의하면 두 벌이 된다. 실패 이유는 error_code가 가리키는 JobError의 reason이고, result_data의 예외 메시지는 내부 정보라 내보내지 않는다.
 * 명세 EMP-05 필드 중 아직 기능이 없는 것(discrepancies, changes, references, verificationStatus, bankSecurityEvents, reviewStatus)은
 * 해당 기능을 만들 때 더한다.
 */
public record IncidentAnalysisResponse(List<Job> jobs, List<Version> versions, Summary summary, List<Event> events) {

    public record Job(long jobId, JobType jobType, Long evidenceVersionId, JobStatus jobStatus, String errorCode,
                      String failureReason, int retryCount, LocalDateTime finishedAt) {
    }

    public record Version(long analysisVersionId, int versionNo, long jobId, JobType jobType, LocalDateTime createdAt,
                          boolean outdated) {
    }

    public record Summary(long analysisVersionId, @JsonRawValue String data) {
    }

    public record Event(long id, long analysisVersionId, LocalDateTime occurredAt, String timePrecision,
                        String description, boolean excluded, @JsonRawValue String evidenceData) {
    }

    public static IncidentAnalysisResponse from(IncidentAnalysis source) {
        return new IncidentAnalysisResponse(
                source.jobs().stream().map(j -> job(j.job(), j.evidenceVersionId())).toList(),
                source.versions().stream().map(IncidentAnalysisResponse::version).toList(),
                source.summary() == null ? null
                        : new Summary(source.summary().version().getId(), source.summary().version().getAnalysisData()),
                source.events().stream().map(IncidentAnalysisResponse::event).toList());
    }

    private static Version version(IncidentAnalysis.Version source) {
        var version = source.version();
        return new Version(version.getId(), version.getVersionNo(), source.job().getId(), source.job().getJobType(),
                version.getCreatedAt(), source.outdated());
    }

    private static Event event(TimelineEvent e) {
        return new Event(e.getId(), e.getAnalysisVersionId(), e.getOccurredAt(), e.getTimePrecision().name(),
                e.getDescription(), e.isExcluded(), e.getEvidenceData());
    }

    private static Job job(AiJob job, Long evidenceVersionId) {
        return new Job(job.getId(), job.getJobType(), evidenceVersionId, job.getStatus(), job.getErrorCode(),
                failureReason(job), job.getRetryCount(), job.getFinishedAt());
    }

    // 일시적 실패로 대기가 된 작업에도 앞 시도의 error_code가 남아 있어 상태와 상관없이 실패 사유를 내려준다.
    private static String failureReason(AiJob job) {
        return job.getErrorCode() == null ? null : JobError.valueOf(job.getErrorCode()).reason();
    }
}
