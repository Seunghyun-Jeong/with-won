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
import com.withwon.integration.ai.service.PersonalInfoMask;
import java.time.LocalDateTime;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * 분석 결과 조회 응답(직원-8, 명세 EMP-05). data/evidenceData는 저장된 JSON을 내보낸다(모양의 주인은 AnalysisRows).
 * AI가 쓴 글은 응답을 만들 때만 개인정보를 가리고 DB 값은 그대로다. 담당자가 입력한 confirmedValue, reason은 가리지 않는다.
 */
public record IncidentAnalysisResponse(List<Job> jobs, List<Version> versions, Summary summary, List<Discrepancy> discrepancies,
                                       List<Change> changes, List<BankEvent> bankSecurityEvents, List<Event> events,
                                       String verificationStatus, FraudClassification fraudType) {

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

    /** 사건 분류. finding은 요약 문장과 같은 모양의 저장된 JSON(근거 배지가 읽는다)이고 reason은 그 표시 텍스트다. */
    public record FraudClassification(String value, String label, String reason, @JsonRawValue String finding,
                                      List<Method> methods, boolean outdated) {
    }

    public record Method(String code, String label) {
    }

    public record BankEvent(long id, String eventType, LocalDateTime occurredAt, Long transactionId,
                            @JsonRawValue String eventData) {
    }

    public static IncidentAnalysisResponse from(IncidentAnalysis source, List<DiscrepancyReviewService.Discrepancy> discrepancies,
            List<BankSecurityEvent> bankSecurityEvents) {
        List<Discrepancy> discrepancyRows = discrepancies.stream().map(d -> new Discrepancy(d.discrepancyId(), PersonalInfoMask.mask(d.aiValue()),
                d.aiStatus(), PersonalInfoMask.maskJson(d.aiEvidence()), d.reviewStatus(), d.confirmedValue(), d.reason(), d.resolvedBy(),
                d.resolvedAt())).toList();
        List<Event> eventRows = source.events().stream().map(IncidentAnalysisResponse::event).toList();
        return new IncidentAnalysisResponse(
                source.jobs().stream().map(j -> job(j.job(), j.evidenceVersionId())).toList(),
                source.versions().stream().map(IncidentAnalysisResponse::version).toList(),
                source.summary() == null ? null
                        : new Summary(source.summary().version().getId(),
                                PersonalInfoMask.maskJson(source.summary().version().getAnalysisData())),
                discrepancyRows,
                source.changes().stream().map(c -> new Change(c.version().getId(), c.job().getJobType(), c.job().getId(),
                        c.beforeVersionId(), c.version().getCreatedAt())).toList(),
                bankSecurityEvents.stream().map(IncidentAnalysisResponse::bankEvent).toList(),
                eventRows,
                verificationStatus(discrepancyRows, eventRows),
                fraudClassification(source.fraudType()));
    }

    private static FraudClassification fraudClassification(IncidentAnalysis.FraudResult source) {
        if (source == null) {
            return null;
        }
        var type = source.stored().fraudType();
        return new FraudClassification(type.name(), type.label(), PersonalInfoMask.mask(source.stored().reason()),
                PersonalInfoMask.maskJson(source.stored().finding()),
                source.methods().stream().map(m -> new Method(m.name(), m.label())).toList(), source.outdated());
    }

    private static BankEvent bankEvent(BankSecurityEvent source) {
        return new BankEvent(source.getId(), source.getEventType(), source.getOccurredAt(), source.getTransactionId(),
                source.getEventData());
    }

    /** 불일치·AI 타임라인 항목의 근거 검증 결과(직원-9) 중 가장 나쁜 값. */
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
                PersonalInfoMask.mask(e.getDescription()), e.isExcluded(), PersonalInfoMask.maskJson(e.getEvidenceData()), e.getSourceType(), e.getPreviousEventId(),
                e.getEditReason(), original == null ? null : new AiOriginal(original.getOccurredAt(),
                        original.getTimePrecision().name(), PersonalInfoMask.mask(original.getDescription()),
                        PersonalInfoMask.maskJson(original.getEvidenceData())));
    }

    // 일시적 실패로 대기가 된 작업에도 앞 시도의 error_code가 남아 있어 상태와 상관없이 실패 사유를 내려준다.
    private static Job job(AiJob job, Long evidenceVersionId) {
        return new Job(job.getId(), job.getJobType(), evidenceVersionId, job.getStatus(), job.getErrorCode(),
                JobError.reasonOf(job.getErrorCode()), job.getRetryCount(), job.getFinishedAt());
    }
}
