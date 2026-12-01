package com.withwon.employee.analysis.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.analysis.service.EmployeeAnalysisService;
import com.withwon.integration.ai.dto.AiJobRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee")
public class EmployeeAnalysisController {

    private final EmployeeAnalysisService service;

    public EmployeeAnalysisController(EmployeeAnalysisService service) {
        this.service = service;
    }

    @GetMapping("/incidents/{incidentId}/analysis")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public IncidentAnalysisResponse get(Authentication authentication, @PathVariable Long incidentId,
            @RequestParam(required = false) Long versionId) {
        return service.get(employeeId(authentication), incidentId, versionId);
    }

    @PostMapping("/jobs/{jobId}/retry")
    @PreAuthorize("hasRole('EMPLOYEE')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AiJobResponse retry(Authentication authentication, @PathVariable Long jobId) {
        return service.retry(employeeId(authentication), jobId);
    }

    @PostMapping("/incidents/{incidentId}/jobs")
    @PreAuthorize("hasRole('EMPLOYEE')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AiJobResponse create(Authentication authentication, @PathVariable Long incidentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody AiJobRequest request) {
        return service.createJob(employeeId(authentication), incidentId, idempotencyKey, request);
    }

    @GetMapping("/jobs/{jobId}")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public AiJobStatusResponse getJob(Authentication authentication, @PathVariable Long jobId) {
        return service.getJob(employeeId(authentication), jobId);
    }

    private static Long employeeId(Authentication authentication) {
        return ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
    }
}
