package com.withwon.domain.application;

import com.withwon.domain.incident.Incident;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(name = "applications")
public class Application {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "application_type", nullable = false, length = 24)
    private String applicationType;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "payment_stop_at")
    private LocalDateTime paymentStopAt;

    @Column(name = "initial_due_at")
    private LocalDateTime initialDueAt;

    @Column(name = "extended_due_at")
    private LocalDateTime extendedDueAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "submit_key", length = 100)
    private String submitKey;

    @Column(name = "submit_request_hash", length = 64)
    private String submitRequestHash;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected Application() {
    }

    public Application(Incident incident, String applicationType, String status) {
        this.incident = incident;
        this.applicationType = applicationType;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public String getApplicationType() {
        return applicationType;
    }

    public String getStatus() {
        return status;
    }

    public Long getVersion() {
        return version;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public String getSubmitKey() {
        return submitKey;
    }

    public String getSubmitRequestHash() {
        return submitRequestHash;
    }

    public void submit(LocalDateTime submittedAt, String submitKey, String requestHash) {
        this.status = "REVIEW";
        this.submittedAt = submittedAt;
        this.submitKey = submitKey;
        this.submitRequestHash = requestHash;
    }

    // EMP-23: 보완 요청이 걸린 신청 절차만 대기 상태로 전이한다(직원-44 상태 머신의 "보완 대기").
    // 이 리터럴은 직원-44 상태 머신이 별도로 구현될 때 거기서 쓰는 값과 맞춰야 한다.
    public void markAwaitingSupplement() {
        this.status = "AWAITING_SUPPLEMENT";
    }

    public void resumeAfterSupplement() {
        if ("AWAITING_SUPPLEMENT".equals(this.status)) this.status = "REVIEW";
    }

    // EMP-25: 철회 요청(직원-33)이 승인되면 해당 신청 절차만 끝난다(직원-34, 직원-44의 "철회(끝)").
    public void withdraw() {
        this.status = "WITHDRAWN";
    }

    // EMP-32: 환급 심사 결정. 환급은 금감원 제출이나 반려에서 끝난다(직원-34). 이 리터럴도 직원-44 상태 머신과 맞춰야 한다.
    public void submitToFss(LocalDateTime closedAt) {
        this.status = "FSS_SUBMITTED";
        this.closedAt = closedAt;
    }

    // EMP-32: 반려는 환급, 자율배상 모두 해당 절차를 끝낸다.
    public void reject(LocalDateTime closedAt) {
        this.status = "REJECTED";
        this.closedAt = closedAt;
    }

    // EMP-32: 자율배상 승인·모의 입금이 끝나면 배상 완료로 절차를 끝낸다(직원-42).
    public void completeCompensation(LocalDateTime closedAt) {
        this.status = "COMPLETED";
        this.closedAt = closedAt;
    }

    private static final java.util.Set<String> TERMINAL_STATUSES =
            java.util.Set.of("FSS_SUBMITTED", "REJECTED", "WITHDRAWN", "COMPLETED");

    /** 직원-44 상태 머신이 따로 구현되기 전까지, 이 신청 절차가 더 진행되지 않는 끝난 상태인지를 EMP-32가 판단하는 임시 기준. */
    public boolean isTerminal() {
        return TERMINAL_STATUSES.contains(status);
    }
}
