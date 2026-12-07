package com.withwon.domain.application;

import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewStateConflictException;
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
        requireStatus("DRAFT");
        this.status = "REVIEW";
        this.submittedAt = submittedAt;
        this.submitKey = submitKey;
        this.submitRequestHash = requestHash;
    }

    // 보완 요청이 걸린 신청 절차만 대기 상태로 전이한다.
    public void markAwaitingSupplement() {
        requireStatus("REVIEW");
        this.status = "AWAITING_SUPPLEMENT";
    }

    public void resumeAfterSupplement() {
        if ("AWAITING_SUPPLEMENT".equals(this.status)) this.status = "REVIEW";
    }

    // EMP-25: 철회 요청(직원-33)이 승인되면 해당 신청 절차만 끝난다(직원-34, 직원-44의 "철회(끝)").
    public void withdraw() {
        requireStatus("REVIEW", "AWAITING_SUPPLEMENT");
        this.status = "WITHDRAWN";
    }

    // 금감원 제출은 심사 결정이며, 환급 절차의 종료는 환급금 확정·환급 완료 뒤에 판정한다.
    public void submitToFss() {
        requireStatus("REVIEW");
        this.status = "FSS_SUBMITTED";
    }

    // EMP-32: 반려는 환급, 자율배상 모두 해당 절차를 끝낸다.
    public void reject(LocalDateTime closedAt) {
        requireStatus("REVIEW");
        this.status = "REJECTED";
        this.closedAt = closedAt;
    }

    // 금감원 제출 뒤 환급은 외부 기관 응답을 차례로 기다린다: 금감원 환급 결정 통지 → 영업점 지급 통지 → 영업점 지급 완료.
    // 영업점 지급 완료 수신은 종료가 아니다. 담당자가 결과 보고서를 확인한 뒤 따로 절차를 종료한다.
    // 금감원·영업점 응답은 아직 연동이 없어 RefundExternalResponseMock이 일정 시간 뒤 대신 보낸다.
    public void receiveFssRefundDecision() {
        requireStatus("FSS_SUBMITTED");
        this.status = "REFUND_CONFIRMED";
    }

    public void notifyBranchPayment() {
        requireStatus("REFUND_CONFIRMED");
    }

    public void receiveBranchPayment() {
        requireStatus("REFUND_CONFIRMED");
        this.status = "BRANCH_PAID";
    }

    public void completeRefund(LocalDateTime completedAt) {
        requireStatus("BRANCH_PAID");
        this.status = "REFUNDED";
        this.closedAt = completedAt;
    }

    public void approveCompensation() {
        requireStatus("REVIEW");
        this.status = "APPROVED";
    }

    public void awaitCompensationPayout() {
        requireStatus("APPROVED");
        this.status = "PAYOUT_PENDING";
    }

    public void completeCompensation(LocalDateTime closedAt) {
        requireStatus("PAYOUT_PENDING");
        this.status = "COMPLETED";
        this.closedAt = closedAt;
    }

    /** 아직 후속 환급·지급이 시작되지 않은 결정을 정정할 때만 심사 상태로 되돌린다. */
    public void prepareDecisionRevision() {
        requireStatus("FSS_SUBMITTED", "APPROVED", "REJECTED");
        this.status = "REVIEW";
        this.closedAt = null;
    }

    private static final java.util.Set<String> TERMINAL_STATUSES =
            java.util.Set.of("REJECTED", "WITHDRAWN", "REFUNDED", "COMPLETED");

    public boolean isTerminal() {
        return TERMINAL_STATUSES.contains(status);
    }

    private void requireStatus(String... allowed) {
        for (String value : allowed) {
            if (value.equals(status)) return;
        }
        throw new ReviewStateConflictException("현재 신청 상태에서는 변경할 수 없습니다: " + status);
    }
}
