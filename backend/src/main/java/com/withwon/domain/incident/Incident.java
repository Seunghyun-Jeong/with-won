package com.withwon.domain.incident;

import com.withwon.domain.customer.Customer;
import com.withwon.domain.employee.Employee;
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
@Table(name = "incidents")
public class Incident {

    // 사건번호 형식의 주인. IncidentRepository.findMaxPcNumber 쿼리도 이 값을 이어 붙여 쓴다.
    public static final String NUMBER_PREFIX = "INC-PC";

    public static String numberOf(long sequence) {
        return String.format("%s%02d", NUMBER_PREFIX, sequence);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_employee_id")
    private Employee assignedEmployee;

    // 제출할 때 매기므로 초안(DRAFT)은 null이다.
    @Column(name = "incident_number", unique = true, length = 40)
    private String incidentNumber;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "recognized_at")
    private LocalDateTime recognizedAt;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "submit_key", length = 100)
    private String submitKey;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    @Column(name = "submit_request_hash", length = 64)
    private String submitRequestHash;

    protected Incident() {
    }

    public Incident(Customer customer, String status, String description) {
        this.customer = customer;
        this.status = status;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public Customer getCustomer() {
        return customer;
    }

    public Employee getAssignedEmployee() {
        return assignedEmployee;
    }

    public String getIncidentNumber() {
        return incidentNumber;
    }

    public String getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public LocalDateTime getRecognizedAt() {
        return recognizedAt;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public Long getVersion() {
        return version;
    }

    public String getSubmitKey() {
        return submitKey;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getSubmitRequestHash() {
        return submitRequestHash;
    }

    public void setSubmitRequest(String submitKey, String submitRequestHash) {
        this.submitKey = submitKey;
        this.submitRequestHash = submitRequestHash;
    }

    public boolean isDraft() {
        return "DRAFT".equals(status);
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    public void assignNumber(String incidentNumber) {
        this.incidentNumber = incidentNumber;
    }

    public void submit(LocalDateTime submittedAt) {
        this.status = "RECEIVED";
        this.submittedAt = submittedAt;
    }

    // EMP-32: 직원-44 상태 머신이 따로 구현되기 전까지, 이 결정으로 사건의 모든 신청 절차가 끝났을 때만 이 호출이 사건을 종결한다.
    public void close(LocalDateTime closedAt) {
        this.status = "CLOSED";
        this.closedAt = closedAt;
    }

    public void reopen() {
        if ("CLOSED".equals(status)) {
            this.status = "RECEIVED";
            this.closedAt = null;
        }
    }
}
