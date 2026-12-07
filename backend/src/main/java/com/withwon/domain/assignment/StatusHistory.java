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
// 배정 이벤트는 incident/employee만, 신청 절차 상태 변경(환급 외부 응답 등)은 application_id까지 채운다.
// customer_id는 아직 쓰는 이벤트가 없다.
@Entity
@Table(name = "status_history")
public class StatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    // 신청 절차 엔티티와 묶지 않고 id만 둔다. 이력은 남기기만 하고, 조회는 시각 비교용 native query에서만 한다.
    @Column(name = "application_id")
    private Long applicationId;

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

    // 외부 기관(모의) 응답으로 바뀐 경우 employee는 null이다. created_at은 DB가 찍으므로 경과 시간도 DB 시각으로 비교해야 한다.
    public static StatusHistory forApplication(Incident incident, Long applicationId, Employee employee,
                                               String fromStatus, String toStatus) {
        StatusHistory history = new StatusHistory();
        history.incident = incident;
        history.applicationId = applicationId;
        history.employee = employee;
        history.eventType = "APPLICATION_STATUS";
        history.fromStatus = fromStatus;
        history.toStatus = toStatus;
        return history;
    }

    public static StatusHistory forRefundBranchNotice(Incident incident, Long applicationId, Employee employee) {
        StatusHistory history = forApplication(incident, applicationId, employee,
                "REFUND_CONFIRMED", "REFUND_CONFIRMED");
        history.eventType = "REFUND_BRANCH_NOTICE";
        return history;
    }

    // 자율배상 영업점 지급 완료 수신. 고객 화면이 쓰는 신청 상태(PAYOUT_PENDING)는 그대로 두고 수신 사실만 이력으로 남긴다.
    public static StatusHistory forCompensationBranchPaid(Incident incident, Long applicationId) {
        StatusHistory history = forApplication(incident, applicationId, null, "PAYOUT_PENDING", "PAYOUT_PENDING");
        history.eventType = "COMPENSATION_BRANCH_PAID";
        return history;
    }

    public Long getApplicationId() {
        return applicationId;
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
