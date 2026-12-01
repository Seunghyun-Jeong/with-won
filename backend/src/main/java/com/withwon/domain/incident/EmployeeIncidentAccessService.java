package com.withwon.domain.incident;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 직원 API가 사건을 열기 전에 거치는 담당자 확인. 담당자(incidents.assigned_employee_id)만 그 사건을 볼 수 있다. */
@Service
public class EmployeeIncidentAccessService {

    private final IncidentRepository incidents;

    public EmployeeIncidentAccessService(IncidentRepository incidents) {
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    public Incident getAssignedIncident(Long employeeId, Long incidentId) {
        Incident incident = incidents.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
        var assigned = incident.getAssignedEmployee();
        if (assigned == null || !assigned.getId().equals(employeeId)) {
            throw new IncidentNotAssignedException();
        }
        return incident;
    }
}
