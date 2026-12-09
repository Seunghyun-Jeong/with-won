package com.withwon.domain.incident;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 담당자가 아닌 직원의 사건 열람 권한(incident_view_grants). 실제 관리자 승인 절차가 없는 시연이라 요청을 받으면 바로 저장하되
 * approved_at을 요청 5초 뒤로 둔다. 스케줄러 없이도 5초 전에는 승인 전, 그 뒤에는 승인된 것으로 읽힌다(모의 금감원이 몇 초 뒤
 * 결과를 넘기는 것과 같은 방식).
 */
@Entity
@Table(name = "incident_view_grants")
public class IncidentViewGrant {

    public static final Duration AUTO_APPROVAL_DELAY = Duration.ofSeconds(5);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    // 화면에서 고른 열람 자료 이름의 JSON 배열
    @Column(nullable = false, columnDefinition = "json")
    private String scope;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "view_until", nullable = false)
    private LocalDate viewUntil;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "approved_at", nullable = false)
    private LocalDateTime approvedAt;

    protected IncidentViewGrant() {
    }

    public IncidentViewGrant(Long incidentId, Long employeeId, String scope, String reason, LocalDate viewUntil,
                             LocalDateTime requestedAt) {
        this.incidentId = incidentId;
        this.employeeId = employeeId;
        this.scope = scope;
        this.reason = reason;
        this.viewUntil = viewUntil;
        this.requestedAt = requestedAt;
        this.approvedAt = requestedAt.plus(AUTO_APPROVAL_DELAY);
    }

    /** 열람 허용 규칙: 승인 시각이 지났고, 오늘이 열람 종료일 이전이거나 같다. */
    public boolean isActiveAt(LocalDateTime now) {
        return !approvedAt.isAfter(now) && !now.toLocalDate().isAfter(viewUntil);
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

    public String getScope() {
        return scope;
    }

    public String getReason() {
        return reason;
    }

    public LocalDate getViewUntil() {
        return viewUntil;
    }

    public LocalDateTime getRequestedAt() {
        return requestedAt;
    }

    public LocalDateTime getApprovedAt() {
        return approvedAt;
    }
}
