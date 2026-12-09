package com.withwon.employee.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.incident.FraudType;
import com.withwon.employee.incident.dto.EmployeeIncidentDetailResponse;
import com.withwon.employee.incident.dto.EmployeeIncidentListResponse;
import com.withwon.employee.incident.service.EmployeeIncidentService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/employee/incidents")
public class EmployeeIncidentController {

    private static final int MAX_PAGE_SIZE = 100;

    private final EmployeeIncidentService employeeIncidentService;

    public EmployeeIncidentController(EmployeeIncidentService employeeIncidentService) {
        this.employeeIncidentService = employeeIncidentService;
    }

    // 기본 정렬은 submittedAt desc. deadline은 Incident 컬럼이 아니라 DB 정렬 기준으로 쓸 수 없다.
    @GetMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<EmployeeIncidentListResponse> list(
            Authentication authentication,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) FraudType fraudType,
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
                principal.userId(), keyword, fraudType, status, applicationType, assignmentStatus,
                startDate, endDate, pageable));
    }

    // include는 APPLICATION_VERSIONS/SUPPLEMENTS/AMENDMENTS/NOTES/REPORTS/DECISIONS 전부 지원한다.
    // compensation/review/documentChecklist는 응답에 없다 — 해당 요구사항(자율배상 계산,
    // 서류 점검 규칙 직원-24)이 구현되면 이 엔드포인트에도 필드를 추가해야 한다.
    @GetMapping("/{incidentId}")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<EmployeeIncidentDetailResponse> detail(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestParam(required = false) List<String> include,
            @RequestParam(required = false) Long applicationId,
            @RequestParam(required = false) Long versionId,
            @RequestParam(required = false) Long reportId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        Set<String> includes = include == null ? Set.of() : Set.copyOf(include);
        return ResponseEntity.ok(employeeIncidentService.getDetail(
                incidentId, principal.userId(), includes, applicationId, versionId, reportId));
    }

    private Sort parseSort(String sort) {
        String[] parts = sort.split(",", 2);
        Sort.Direction direction = parts.length > 1 && parts[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(direction, parts[0]);
    }
}
