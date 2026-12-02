package com.withwon.domain.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// audit_logs 테이블. 사건 조회, 상태 변경, 보고서 수정 등 주요 행위를 기록한다(직원-45).
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id")
    private Long incidentId;

    @Column(name = "employee_id")
    private Long employeeId;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(name = "target_type", nullable = false, length = 40)
    private String targetType;

    @Column(name = "target_id")
    private Long targetId;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected AuditLog() {
    }

    public static AuditLog of(Long incidentId, Long employeeId, String action, String targetType, Long targetId) {
        AuditLog log = new AuditLog();
        log.incidentId = incidentId;
        log.employeeId = employeeId;
        log.action = action;
        log.targetType = targetType;
        log.targetId = targetId;
        return log;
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

    public String getAction() {
        return action;
    }

    public String getTargetType() {
        return targetType;
    }

    public Long getTargetId() {
        return targetId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
