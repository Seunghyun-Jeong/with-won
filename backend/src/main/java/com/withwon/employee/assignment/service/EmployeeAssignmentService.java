package com.withwon.employee.assignment.service;

import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.employee.assignment.controller.IncidentAlreadyAssignedException;
import com.withwon.employee.assignment.controller.IncidentNotFoundException;
import com.withwon.employee.assignment.dto.AssignIncidentResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@Transactional
public class EmployeeAssignmentService {

    private final IncidentRepository incidentRepository;
    private final EmployeeRepository employeeRepository;
    private final StatusHistoryRepository statusHistoryRepository;
    private final AuditLogRepository auditLogRepository;

    public EmployeeAssignmentService(IncidentRepository incidentRepository,
                                     EmployeeRepository employeeRepository,
                                     StatusHistoryRepository statusHistoryRepository,
                                     AuditLogRepository auditLogRepository) {
        this.incidentRepository = incidentRepository;
        this.employeeRepository = employeeRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.auditLogRepository = auditLogRepository;
    }

    // EMP-04/직원-13: 조건부 UPDATE로 먼저 선점을 시도한다. 실패(row=0)하면 DB를 다시 읽어서
    // "이미 나에게 배정돼 있다 = 재시도"인지, "남에게 뺏겼다/배정 불가 상태 = 진짜 충돌"인지 가른다.
    public AssignIncidentResponse assign(Long incidentId, Long requesterEmployeeId) {
        if (!incidentRepository.existsById(incidentId)) {
            throw new IncidentNotFoundException();
        }

        // getReferenceById는 실제 SELECT 없이 프록시만 돌려준다 — UPDATE의 FK 값으로만 쓸 거라 충분하다.
        var requester = employeeRepository.getReferenceById(requesterEmployeeId);
        LocalDateTime assignedAt = LocalDateTime.now();
        int updated = incidentRepository.assignIfUnassigned(incidentId, requester, assignedAt);

        if (updated == 1) {
            Incident assigned = incidentRepository.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
            statusHistoryRepository.save(StatusHistory.forAssignment(
                    assigned, assigned.getAssignedEmployee(), "RECEIVED", "IN_REVIEW"));
            auditLogRepository.save(AuditLog.of(incidentId, requesterEmployeeId, "ASSIGN", "INCIDENT", incidentId));
            return AssignIncidentResponse.from(assigned);
        }

        Incident current = incidentRepository.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
        boolean alreadyMine = current.getAssignedEmployee() != null
                && current.getAssignedEmployee().getId().equals(requesterEmployeeId);
        if (alreadyMine) {
            return AssignIncidentResponse.from(current);
        }
        throw new IncidentAlreadyAssignedException();
    }
}
