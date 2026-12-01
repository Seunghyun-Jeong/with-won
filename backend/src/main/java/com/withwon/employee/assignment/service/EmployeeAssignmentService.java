package com.withwon.employee.assignment.service;

import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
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

    public EmployeeAssignmentService(IncidentRepository incidentRepository,
                                     EmployeeRepository employeeRepository,
                                     StatusHistoryRepository statusHistoryRepository) {
        this.incidentRepository = incidentRepository;
        this.employeeRepository = employeeRepository;
        this.statusHistoryRepository = statusHistoryRepository;
    }

    // EMP-04/직원-13: 조건부 UPDATE로 먼저 선점을 시도한다. 실패(row=0)하면 DB를 다시 읽어서
    // "이미 나에게 배정돼 있다 = 재시도"인지, "남에게 뺏겼다/배정 불가 상태 = 진짜 충돌"인지 가른다.
    // Idempotency-Key 값 자체는 저장하지 않는다 — 이 동작은 몇 번을 호출해도 "결국 내가 담당자"인
    // 업무적으로 멱등한 동작이라, 키를 저장/대조하는 실익이 적다고 판단함(사용자 확인 완료).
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
