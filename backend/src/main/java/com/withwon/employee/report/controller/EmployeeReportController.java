package com.withwon.employee.report.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.report.service.ReportEditService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/reports/{reportId}")
public class EmployeeReportController {

    private final ReportEditService service;

    public EmployeeReportController(ReportEditService service) {
        this.service = service;
    }

    // EMP-34.
    @PatchMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public PatchReportResponse update(Authentication authentication, @PathVariable Long reportId,
            @Valid @RequestBody PatchReportRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.update(principal.userId(), reportId, request);
    }
}
