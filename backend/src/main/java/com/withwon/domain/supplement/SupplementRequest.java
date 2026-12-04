package com.withwon.domain.supplement;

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

import java.time.LocalDateTime;

@Entity
@Table(name = "supplement_requests")
public class SupplementRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "refund_target", nullable = false)
    private boolean refundTarget;

    @Column(name = "compensation_target", nullable = false)
    private boolean compensationTarget;

    @Column(nullable = false, columnDefinition = "text")
    private String message;

    @Column(name = "required_items", columnDefinition = "json")
    private String requiredItems;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    @Column(name = "request_key", length = 100, unique = true)
    private String requestKey;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    protected SupplementRequest() {
    }

    public SupplementRequest(Incident incident, Long employeeId, boolean refundTarget, boolean compensationTarget,
                             String message, String requiredItems, String status, LocalDateTime dueAt,
                             LocalDateTime sentAt, String requestKey, String requestHash) {
        this.incident = incident;
        this.employeeId = employeeId;
        this.refundTarget = refundTarget;
        this.compensationTarget = compensationTarget;
        this.message = message;
        this.requiredItems = requiredItems;
        this.status = status;
        this.dueAt = dueAt;
        this.sentAt = sentAt;
        this.requestKey = requestKey;
        this.requestHash = requestHash;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Long getId() {
        return id;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public Long getIncidentId() {
        return incident.getId();
    }

    public Long getIncidentVersion() {
        return incident.getVersion();
    }

    public boolean isRefundTarget() {
        return refundTarget;
    }

    public boolean isCompensationTarget() {
        return compensationTarget;
    }

    public String getMessage() {
        return message;
    }

    public String getRequiredItems() {
        return requiredItems;
    }

    public String getStatus() {
        return status;
    }

    public void markResponded() {
        this.status = "RESPONDED";
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
