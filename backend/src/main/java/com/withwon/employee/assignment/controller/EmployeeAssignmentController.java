package com.withwon.employee.assignment.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.assignment.dto.AssignIncidentResponse;
import com.withwon.employee.assignment.service.EmployeeAssignmentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents")
public class EmployeeAssignmentController {

    private final EmployeeAssignmentService employeeAssignmentService;

    public EmployeeAssignmentController(EmployeeAssignmentService employeeAssignmentService) {
        this.employeeAssignmentService = employeeAssignmentService;
    }

    // EMP-04. 조건부 UPDATE(한 명만 성공)와 "이미 내가 배정됨" 재시도 경로 덕에 이 동작은 업무적으로 이미 멱등하다.
    // 그래도 명세의 요청 필드라 헤더는 받아 빈 값만 막는다(저장·대조는 하지 않는다).
    @PostMapping("/{incidentId}/assign")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<AssignIncidentResponse> assign(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        if (idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(employeeAssignmentService.assign(incidentId, principal.userId()));
    }
}
