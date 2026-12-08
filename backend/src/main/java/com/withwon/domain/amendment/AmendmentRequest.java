package com.withwon.domain.amendment;

import com.withwon.domain.application.Application;
import com.withwon.domain.incident.Incident;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.JoinTable;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "amendment_requests")
public class AmendmentRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id")
    private Application application;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "amendment_request_applications",
            joinColumns = @JoinColumn(name = "amendment_request_id"),
            inverseJoinColumns = @JoinColumn(name = "application_id"))
    private List<Application> applications;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "request_type", nullable = false, length = 32)
    private String requestType;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(nullable = false, columnDefinition = "text")
    private String reason;

    @Column(name = "change_data", nullable = false, columnDefinition = "json")
    private String changeData;

    @Column(name = "review_reason", columnDefinition = "text")
    private String reviewReason;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "request_key", nullable = false, unique = true, length = 100)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected AmendmentRequest() {
    }

    public AmendmentRequest(Incident incident, Application application, Long customerId,
                            String requestType, String status, String reason, String changeData,
                            String requestKey, String requestHash) {
        this(incident, application == null ? List.of() : List.of(application), customerId,
                requestType, status, reason, changeData, requestKey, requestHash);
    }

    public AmendmentRequest(Incident incident, List<Application> applications, Long customerId,
                            String requestType, String status, String reason, String changeData,
                            String requestKey, String requestHash) {
        this.incident = incident;
        this.applications = List.copyOf(applications);
        this.application = this.applications.isEmpty() ? null : this.applications.get(0);
        this.customerId = customerId;
        this.requestType = requestType;
        this.status = status;
        this.reason = reason;
        this.changeData = changeData;
        this.requestKey = requestKey;
        this.requestHash = requestHash;
    }

    public Long getId() {
        return id;
    }

    public Application getApplication() {
        return application;
    }

    public List<Application> getApplications() {
        return applications == null ? List.of() : List.copyOf(applications);
    }

    public Long getCustomerId() {
        return customerId;
    }

    public String getRequestType() {
        return requestType;
    }

    public String getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public String getChangeData() {
        return changeData;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Long getIncidentVersion() {
        return incident.getVersion();
    }

    public Incident getIncident() {
        return incident;
    }

    // EMP-25: 승인/반려 결정. 승인 시에만 반영되는 쪽(신청서 변경·철회)은 호출한 서비스가 따로 처리한다.
    public void decide(String status, String reviewReason, LocalDateTime reviewedAt) {
        this.status = status;
        this.reviewReason = reviewReason;
        this.reviewedAt = reviewedAt;
    }
}
