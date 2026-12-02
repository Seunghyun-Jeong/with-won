package com.withwon.domain.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 직원 검토 이력 한 줄(application_reviews). 같은 대상을 다시 검토하면 행을 더하고 previous_review_id로 앞 행을 가리킨다(version_no는 앞 행 + 1).
 * review_data.targetId가 대상이다. 신청서 검토(EMP-15)도 같은 표를 쓸 수 있어 application_id, form_version_id는 다루지 않는다.
 */
@Entity
@Table(name = "application_reviews")
public class ApplicationReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "review_type", nullable = false, length = 32)
    private String reviewType;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "review_data", columnDefinition = "json")
    private String reviewData;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    @Column(name = "previous_review_id")
    private Long previousReviewId;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    protected ApplicationReview() {
    }

    public ApplicationReview(Long incidentId, Long employeeId, String reviewType, String status, String reviewData,
                             String note, LocalDateTime confirmedAt, Long previousReviewId, int versionNo) {
        this.incidentId = incidentId;
        this.employeeId = employeeId;
        this.reviewType = reviewType;
        this.status = status;
        this.reviewData = reviewData;
        this.note = note;
        this.confirmedAt = confirmedAt;
        this.previousReviewId = previousReviewId;
        this.versionNo = versionNo;
    }

    public Long getId() {
        return id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public String getReviewType() {
        return reviewType;
    }

    public String getStatus() {
        return status;
    }

    public String getReviewData() {
        return reviewData;
    }

    public String getNote() {
        return note;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getConfirmedAt() {
        return confirmedAt;
    }

    public Long getPreviousReviewId() {
        return previousReviewId;
    }

    public int getVersionNo() {
        return versionNo;
    }
}
