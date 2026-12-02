package com.withwon.domain.bank;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 모의 은행 내부 기록 한 줄(bank_security_events, 직원-20). 접속 로그, 기기 정보, FDS 탐지와 경고 안내, 추가인증,
 * 거래 차단 이력, 안내에 대한 고객 응답을 담는다. 실제 시스템 연동이 아니라 모의 데이터이고 고객에게는 비공개다(직원-46).
 * 사건과 직접 연결되지 않고 고객 단위로 쌓이며, 사건 조회는 그 사건 고객의 기록을 시각 순으로 읽는다.
 */
@Entity
@Table(name = "bank_security_events")
public class BankSecurityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "transaction_id")
    private Long transactionId;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    @Column(name = "event_data", nullable = false, columnDefinition = "json")
    private String eventData;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected BankSecurityEvent() {
    }

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public String getEventType() {
        return eventType;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getEventData() {
        return eventData;
    }
}
