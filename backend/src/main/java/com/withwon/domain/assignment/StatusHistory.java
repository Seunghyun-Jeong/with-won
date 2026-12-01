package com.withwon.domain.assignment;

import com.withwon.domain.employee.Employee;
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

// status_history 테이블. 사건 상태/배정 변경 이력을 남긴다(직원-45 감사 로그와는 별개 테이블).
// application_id/customer_id는 다른 이벤트(신청 절차 상태 변경 등)에서 쓰는 칼럼이라
// 지금(배정)은 incident/employee만 채운다.
@Entity
@Table(name = "status_history")
public class StatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @Column(name = "event_type", nullable = false, length = 32)
    private String eventType;

    @Column(name = "from_status", length = 32)
    private String fromStatus;

    @Column(name = "to_status", length = 32)
    private String toStatus;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected StatusHistory() {
    }

    public static StatusHistory forAssignment(Incident incident, Employee employee,
                                              String fromStatus, String toStatus) {
        StatusHistory history = new StatusHistory();
        history.incident = incident;
        history.employee = employee;
        history.eventType = "ASSIGNMENT";
        history.fromStatus = fromStatus;
        history.toStatus = toStatus;
        return history;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public Employee getEmployee() {
        return employee;
    }

    public String getEventType() {
        return eventType;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
