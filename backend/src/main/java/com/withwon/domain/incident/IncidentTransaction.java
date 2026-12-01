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

@Entity
@Table(name = "incident_transactions")
public class IncidentTransaction {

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

    protected IncidentTransaction() {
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

    public String getReviewStatus() {
        return reviewStatus;
    }
}
