package com.withwon.employee.report.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.report.service.ReportEditService;
import com.withwon.employee.report.service.ReportPdfService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/reports/{reportId}")
public class EmployeeReportController {

    private final ReportEditService service;
    private final ReportPdfService pdfService;

    public EmployeeReportController(ReportEditService service, ReportPdfService pdfService) {
        this.service = service;
        this.pdfService = pdfService;
    }

    // EMP-34.
    @PatchMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public PatchReportResponse update(Authentication authentication, @PathVariable Long reportId,
            @Valid @RequestBody PatchReportRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.update(principal.userId(), reportId, request);
    }

    // EMP-35.
    @GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasRole('EMPLOYEE')")
    public byte[] pdf(Authentication authentication, @PathVariable Long reportId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return pdfService.render(principal.userId(), reportId);
    }
}
