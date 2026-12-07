package com.withwon.domain.incident;

import com.withwon.domain.transaction.BankTransaction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "incident_transactions")
public class IncidentTransaction {

    public static final String STATUS_CONFIRMED = "CONFIRMED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private BankTransaction transaction;

    @Column(name = "refund_target", nullable = false)
    private boolean refundTarget;

    @Column(name = "compensation_target", nullable = false)
    private boolean compensationTarget;

    @Column(name = "review_status", nullable = false, length = 32)
    private String reviewStatus;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    // 확정된 거래는 이 컬럼에 자기 transaction_id를 채운다. UNIQUE 제약이라 같은 거래가
    // 다른 사건에서 또 확정되는 걸 DB가 막는다(사건 간 중복 금지).
    @Column(name = "reserved_transaction_id")
    private Long reservedTransactionId;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected IncidentTransaction() {
    }

    public IncidentTransaction(Incident incident, BankTransaction transaction,
                               boolean refundTarget, boolean compensationTarget, String reviewStatus) {
        this.incident = incident;
        this.transaction = transaction;
        this.refundTarget = refundTarget;
        this.compensationTarget = compensationTarget;
        this.reviewStatus = reviewStatus;
    }

    public void confirm(String reason, Long employeeId, LocalDateTime reviewedAt) {
        this.reviewStatus = STATUS_CONFIRMED;
        this.reviewReason = reason;
        this.reviewedBy = employeeId;
        this.reviewedAt = reviewedAt;
        this.reservedTransactionId = this.transaction.getId();
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public BankTransaction getTransaction() {
        return transaction;
    }

    public boolean isRefundTarget() {
        return refundTarget;
    }

    public boolean isCompensationTarget() {
        return compensationTarget;
    }

    public void updateDraftTargets(boolean refundTarget, boolean compensationTarget) {
        this.refundTarget = refundTarget;
        this.compensationTarget = compensationTarget;
    }

    public String getReviewStatus() {
        return reviewStatus;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public Long getReservedTransactionId() {
        return reservedTransactionId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
