package com.withwon.domain.incident;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Optional;

/**
 * 직원 API가 사건을 열기 전에 거치는 확인. 담당자(incidents.assigned_employee_id)만 수정하고, 읽기 API는 승인된 열람 권한이
 * 있는 직원도 연다(열람 허용 규칙은 findActiveGrant 한 곳).
 */
@Service
public class EmployeeIncidentAccessService {

    private final IncidentRepository incidents;
    private final IncidentViewGrantRepository grants;

    public EmployeeIncidentAccessService(IncidentRepository incidents, IncidentViewGrantRepository grants) {
        this.incidents = incidents;
        this.grants = grants;
    }

    @Transactional(readOnly = true)
    public Incident getAssignedIncident(Long employeeId, Long incidentId) {
        Incident incident = incidents.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
        if (!isAssignedTo(incident, employeeId)) {
            throw new IncidentNotAssignedException();
        }
        return incident;
    }

    /** 읽기 전용 API용. 담당자이거나 지금 유효한 열람 권한이 있으면 연다. */
    @Transactional(readOnly = true)
    public Incident getViewableIncident(Long employeeId, Long incidentId) {
        Incident incident = incidents.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
        if (!isAssignedTo(incident, employeeId) && findActiveGrant(employeeId, incidentId).isEmpty()) {
            throw new IncidentNotAssignedException();
        }
        return incident;
    }

    /** 지금 유효한 열람 권한. 여러 건이면 종료일이 가장 늦은 것이다. */
    @Transactional(readOnly = true)
    public Optional<IncidentViewGrant> findActiveGrant(Long employeeId, Long incidentId) {
        LocalDateTime now = LocalDateTime.now();
        return grants.findAllByIncidentIdAndEmployeeId(incidentId, employeeId).stream()
                .filter(grant -> grant.isActiveAt(now))
                .max(Comparator.comparing(IncidentViewGrant::getViewUntil));
    }

    private static boolean isAssignedTo(Incident incident, Long employeeId) {
        var assigned = incident.getAssignedEmployee();
        return assigned != null && assigned.getId().equals(employeeId);
    }
}
