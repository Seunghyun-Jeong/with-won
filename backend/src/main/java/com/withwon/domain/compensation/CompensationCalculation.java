package com.withwon.domain.compensation;

import com.withwon.domain.application.Application;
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

/** 자율배상 산정 한 줄(compensation_calculations, EMP-31, 직원-38). 입력값과 계좌별 계산 과정을 그대로 남겨 재계산 없이 근거를 보여준다. */
@Entity
@Table(name = "compensation_calculations")
public class CompensationCalculation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "source_incident_version", nullable = false)
    private long sourceIncidentVersion;

    @Column(name = "eligible_amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal eligibleAmount;

    @Column(name = "allocated_refund", nullable = false, precision = 18, scale = 0)
    private BigDecimal allocatedRefund;

    @Column(name = "base_amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal baseAmount;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal rate;

    @Column(name = "compensation_amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal compensationAmount;

    @Column(name = "check_results", nullable = false, columnDefinition = "json")
    private String checkResults;

    @Column(name = "calculation_data", nullable = false, columnDefinition = "json")
    private String calculationData;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "policy_version", nullable = false, length = 20)
    private String policyVersion;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected CompensationCalculation() {
    }

    public CompensationCalculation(Application application, Long employeeId, int versionNo, long sourceIncidentVersion,
            BigDecimal eligibleAmount, BigDecimal allocatedRefund, BigDecimal baseAmount, BigDecimal rate,
            BigDecimal compensationAmount, String checkResults, String calculationData, String reason, String policyVersion) {
        this.application = application;
        this.employeeId = employeeId;
        this.versionNo = versionNo;
        this.sourceIncidentVersion = sourceIncidentVersion;
        this.eligibleAmount = eligibleAmount;
        this.allocatedRefund = allocatedRefund;
        this.baseAmount = baseAmount;
        this.rate = rate;
        this.compensationAmount = compensationAmount;
        this.checkResults = checkResults;
        this.calculationData = calculationData;
        this.reason = reason;
        this.policyVersion = policyVersion;
    }

    public Long getId() {
        return id;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public long getSourceIncidentVersion() {
        return sourceIncidentVersion;
    }

    public BigDecimal getEligibleAmount() {
        return eligibleAmount;
    }

    public BigDecimal getAllocatedRefund() {
        return allocatedRefund;
    }

    public BigDecimal getBaseAmount() {
        return baseAmount;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getCompensationAmount() {
        return compensationAmount;
    }

    public String getCheckResults() {
        return checkResults;
    }

    public String getCalculationData() {
        return calculationData;
    }

    public String getPolicyVersion() {
        return policyVersion;
    }
}
