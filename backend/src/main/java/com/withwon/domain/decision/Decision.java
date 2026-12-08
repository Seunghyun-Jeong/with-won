package com.withwon.domain.decision;

import com.withwon.domain.account.Account;
import com.withwon.domain.application.Application;
import com.withwon.domain.compensation.CompensationCalculation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 절차별 심사 결정 한 줄(decisions, EMP-32, 직원-34/39/40/42). 정정(EMP-36)은 previousDecisionId로 이전 결정을 가리키는 새 행이다. */
@Entity
@Table(name = "decisions")
public class Decision {

    public static final String TYPE_SUBMIT_TO_FSS = "SUBMIT_TO_FSS";
    public static final String TYPE_APPROVE = "APPROVE";
    public static final String TYPE_REJECT = "REJECT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calculation_id")
    private CompensationCalculation calculation;

    @Column(name = "previous_decision_id")
    private Long previousDecisionId;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "decision_type", nullable = false, length = 32)
    private String decisionType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "internal_evidence", columnDefinition = "json")
    private String internalEvidence;

    @Column(name = "notice_text", columnDefinition = "TEXT")
    private String noticeText;

    @Column(precision = 18, scale = 0)
    private BigDecimal amount;

    @Column(name = "decided_at", nullable = false)
    private LocalDateTime decidedAt;

    @Column(name = "request_key", nullable = false, unique = true, length = 100)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payout_account_id")
    private Account payoutAccount;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected Decision() {
    }

    public Decision(Application application, Long employeeId, CompensationCalculation calculation,
            Long previousDecisionId, int versionNo, String decisionType, String reason, String internalEvidence,
            String noticeText, BigDecimal amount, LocalDateTime decidedAt, String requestKey, String requestHash,
            Account payoutAccount) {
        this.application = application;
        this.employeeId = employeeId;
        this.calculation = calculation;
        this.previousDecisionId = previousDecisionId;
        this.versionNo = versionNo;
        this.decisionType = decisionType;
        this.reason = reason;
        this.internalEvidence = internalEvidence;
        this.noticeText = noticeText;
        this.amount = amount;
        this.decidedAt = decidedAt;
        this.requestKey = requestKey;
        this.requestHash = requestHash;
        this.payoutAccount = payoutAccount;
    }

    public Long getId() {
        return id;
    }

    public Application getApplication() {
        return application;
    }

    public CompensationCalculation getCalculation() {
        return calculation;
    }

    public Long getPreviousDecisionId() {
        return previousDecisionId;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionType() {
        return decisionType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getNoticeText() {
        return noticeText;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public Account getPayoutAccount() {
        return payoutAccount;
    }
}
