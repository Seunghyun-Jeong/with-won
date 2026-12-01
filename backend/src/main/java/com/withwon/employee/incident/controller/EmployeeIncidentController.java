package com.withwon.employee.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.incident.dto.EmployeeIncidentListResponse;
import com.withwon.employee.incident.service.EmployeeIncidentService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/employee/incidents")
public class EmployeeIncidentController {

    private static final int MAX_PAGE_SIZE = 100;

    private final EmployeeIncidentService employeeIncidentService;

    public EmployeeIncidentController(EmployeeIncidentService employeeIncidentService) {
        this.employeeIncidentService = employeeIncidentService;
    }

    // EMP-02. 기본 정렬은 submittedAt desc — deadline은 Incident 컬럼이 아니라
    // DB 레벨 "기한 임박 우선" 정렬은 아직 지원하지 않는다(추후 보완 필요).
    @GetMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<EmployeeIncidentListResponse> list(
            Authentication authentication,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String applicationType,
            @RequestParam(required = false) String assignmentStatus,
            @RequestParam(required = false) LocalDateTime startDate,
            @RequestParam(required = false) LocalDateTime endDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "submittedAt,desc") String sort) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be non-negative and size must be between 1 and 100.");
        }
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var pageable = PageRequest.of(page, size, parseSort(sort));
        return ResponseEntity.ok(employeeIncidentService.search(
                principal.userId(), keyword, status, applicationType, assignmentStatus,
                startDate, endDate, pageable));
    }

    private Sort parseSort(String sort) {
        String[] parts = sort.split(",", 2);
        Sort.Direction direction = parts.length > 1 && parts[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(direction, parts[0]);
    }
}
