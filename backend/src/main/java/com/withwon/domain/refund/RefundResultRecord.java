package com.withwon.domain.refund;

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

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "refund_result_records")
public class RefundResultRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    // 지금 값을 등록한 직원. 같은 계좌를 다시 등록하면 그 직원으로 바뀐다.
    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "fraud_bank_code", nullable = false, length = 20)
    private String fraudBankCode;

    @Column(name = "fraud_account_number", nullable = false, length = 40)
    private String fraudAccountNumber;

    @Column(name = "refund_amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal refundAmount;

    @Column(name = "notice_date", nullable = false)
    private LocalDate noticeDate;

    @Column(name = "version_no", nullable = false)
    private Integer versionNo;

    protected RefundResultRecord() {
    }

    public RefundResultRecord(Incident incident, Long employeeId, String fraudBankCode, String fraudAccountNumber,
            BigDecimal refundAmount, LocalDate noticeDate) {
        this.incident = incident;
        this.employeeId = employeeId;
        this.fraudBankCode = fraudBankCode;
        this.fraudAccountNumber = fraudAccountNumber;
        this.refundAmount = refundAmount;
        this.noticeDate = noticeDate;
        this.versionNo = 1;
    }

    // EMP-27: 같은 계좌를 다시 등록하면 새 행을 만들지 않고 덮어써서 버전만 올린다(upsert).
    public void update(Long employeeId, BigDecimal refundAmount, LocalDate noticeDate) {
        this.employeeId = employeeId;
        this.refundAmount = refundAmount;
        this.noticeDate = noticeDate;
        this.versionNo = this.versionNo + 1;
    }

    public Long getId() {
        return id;
    }

    public String getFraudBankCode() {
        return fraudBankCode;
    }

    public String getFraudAccountNumber() {
        return fraudAccountNumber;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public LocalDate getNoticeDate() {
        return noticeDate;
    }

    public Integer getVersionNo() {
        return versionNo;
    }
}
