package com.withwon.domain.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * AI 분석 작업 한 건이자 큐의 항목 하나(직원-4). 폴러가 QUEUED를 차례로 가져와 처리한다.
 * requested_by는 담당 직원이 요청한 작업(EMP-06)에만 채우고, 시스템이 만든 자동 작업은 비워 둔다. requested_customer_id는 고객 요청 작업이 없어 비워 둔다. retry_count는 일시적 실패로 다시 대기가 된 횟수(직원-8)이고, 사람이 FAILED를 다시 돌리면 0으로 돌아간다.
 */
@Entity
@Table(name = "ai_jobs")
public class AiJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 32)
    private JobType jobType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private JobStatus status;

    @Column(name = "input_fingerprint", nullable = false, length = 64)
    private String inputFingerprint;

    @Column(name = "request_key", nullable = false, unique = true, length = 100)
    private String requestKey;

    @Column(name = "request_data", columnDefinition = "json")
    private String requestData;

    @Column(name = "call_history", columnDefinition = "json")
    private String callHistory;

    @Enumerated(EnumType.STRING)
    @Column(name = "masking_status", nullable = false, length = 24)
    private MaskingStatus maskingStatus;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "format_retry_count", nullable = false)
    private int formatRetryCount;

    @Column(name = "result_data", columnDefinition = "json")
    private String resultData;

    protected AiJob() {
    }

    public AiJob(Long incidentId, JobType jobType, String inputFingerprint, String requestKey,
                 String requestData, String requestHash) {
        this(incidentId, jobType, inputFingerprint, requestKey, requestData, requestHash, null);
    }

    /** 담당 직원이 요청한 작업. requestedBy는 직원 id */
    public AiJob(Long incidentId, JobType jobType, String inputFingerprint, String requestKey,
                 String requestData, String requestHash, Long requestedBy) {
        this.requestedBy = requestedBy;
        this.incidentId = incidentId;
        this.jobType = jobType;
        this.status = JobStatus.QUEUED;
        this.inputFingerprint = inputFingerprint;
        this.requestKey = requestKey;
        this.requestData = requestData;
        this.requestHash = requestHash;
        this.maskingStatus = MaskingStatus.PENDING;
    }

    /** 일을 끝내 DONE으로 바꾼다. resultData는 없으면 null. */
    public void complete(MaskingStatus maskingStatus, String callHistory, String resultData, LocalDateTime now) {
        this.status = JobStatus.DONE;
        this.maskingStatus = maskingStatus;
        this.errorCode = null;
        this.callHistory = callHistory;
        this.resultData = resultData;
        this.finishedAt = now;
    }

    /**
     * 일시적 실패라 다시 대기로 돌린다. ai_jobs에 다음 시도 시각 컬럼이 없어(팀원 V1) finished_at(이 시도가 끝난 시각)부터
     * RetryPolicy 간격을 센다. 컬럼을 더하는 건 팀원과 정할 일이다. error는 이번 시도의 실패 이유다.
     */
    public void retryLater(JobError error, String callHistory, String resultData, LocalDateTime now) {
        this.status = JobStatus.QUEUED;
        this.retryCount++;
        this.errorCode = error.name();
        this.callHistory = callHistory;
        this.resultData = resultData;
        this.finishedAt = now;
    }

    /** 실패로 끝낸다. callHistory와 resultData는 없으면 null. */
    public void fail(JobError error, String callHistory, String resultData, LocalDateTime now) {
        this.status = JobStatus.FAILED;
        this.errorCode = error.name();
        this.callHistory = callHistory;
        this.resultData = resultData;
        this.finishedAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public Long getRequestedBy() {
        return requestedBy;
    }

    public JobType getJobType() {
        return jobType;
    }

    public JobStatus getStatus() {
        return status;
    }

    public String getInputFingerprint() {
        return inputFingerprint;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public String getRequestData() {
        return requestData;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getCallHistory() {
        return callHistory;
    }

    public MaskingStatus getMaskingStatus() {
        return maskingStatus;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public String getResultData() {
        return resultData;
    }
}
