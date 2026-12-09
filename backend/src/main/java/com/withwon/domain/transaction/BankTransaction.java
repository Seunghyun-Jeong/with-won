package com.withwon.domain.transaction;

import com.withwon.domain.account.Account;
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

@Entity
@Table(name = "transactions")
public class BankTransaction {

    public static final String DIRECTION_IN = "IN";
    public static final String CHANNEL_SYSTEM = "SYSTEM";
    public static final String TYPE_COMPENSATION_PAYOUT = "COMPENSATION_PAYOUT";
    public static final String TYPE_REFUND_PAYOUT = "REFUND_PAYOUT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(name = "decision_id", unique = true)
    private Long decisionId;

    @Column(name = "application_id", unique = true)
    private Long applicationId;

    @Column(nullable = false, length = 16)
    private String direction;

    @Column(nullable = false, precision = 18, scale = 0)
    private BigDecimal amount;

    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    @Column(nullable = false, length = 32)
    private String channel;

    @Column(name = "transaction_type", nullable = false, length = 32)
    private String transactionType;

    protected BankTransaction() {
    }

    // EMP-32: 자율배상 승인 결정을 고객의 모의 원장 계좌에 입금하는 거래. decisionId는 UNIQUE라 결정 하나에 입금 하나만 생긴다.
    public static BankTransaction compensationPayout(Account account, Long decisionId, BigDecimal amount, LocalDateTime occurredAt) {
        BankTransaction tx = new BankTransaction();
        tx.account = account;
        tx.decisionId = decisionId;
        tx.direction = DIRECTION_IN;
        tx.amount = amount;
        tx.occurredAt = occurredAt;
        tx.channel = CHANNEL_SYSTEM;
        tx.transactionType = TYPE_COMPENSATION_PAYOUT;
        return tx;
    }

    // 영업점 지급 완료를 받은 환급금을 고객 계좌에 입금하는 거래. applicationId는 UNIQUE라 환급 신청 하나에 입금 하나만 생긴다.
    public static BankTransaction refundPayout(Account account, Long applicationId, BigDecimal amount, LocalDateTime occurredAt) {
        BankTransaction tx = new BankTransaction();
        tx.account = account;
        tx.applicationId = applicationId;
        tx.direction = DIRECTION_IN;
        tx.amount = amount;
        tx.occurredAt = occurredAt;
        tx.channel = CHANNEL_SYSTEM;
        tx.transactionType = TYPE_REFUND_PAYOUT;
        return tx;
    }

    public Long getId() {
        return id;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public Long getApplicationId() {
        return applicationId;
    }
}
