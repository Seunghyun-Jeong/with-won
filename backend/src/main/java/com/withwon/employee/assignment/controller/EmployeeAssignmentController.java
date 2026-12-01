package com.withwon.employee.assignment.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.assignment.dto.AssignIncidentResponse;
import com.withwon.employee.assignment.service.EmployeeAssignmentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents")
public class EmployeeAssignmentController {

    private final EmployeeAssignmentService employeeAssignmentService;

    public EmployeeAssignmentController(EmployeeAssignmentService employeeAssignmentService) {
        this.employeeAssignmentService = employeeAssignmentService;
    }

    // EMP-04. Idempotency-Key는 명세에 있지만 이 동작은 업무적으로 멱등해서 저장/대조하지
    // 않는다(Service 쪽 주석 참고) — 헤더는 받되 로깅 외 용도로는 안 쓴다.
    @PostMapping("/{incidentId}/assign")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<AssignIncidentResponse> assign(
            Authentication authentication,
            @PathVariable Long incidentId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(employeeAssignmentService.assign(incidentId, principal.userId()));
    }
}
