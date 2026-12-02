package com.withwon.employee.refund.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.refund.service.RefundResultService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/refund-results")
public class EmployeeRefundController {

    private final RefundResultService service;

    public EmployeeRefundController(RefundResultService service) {
        this.service = service;
    }

    // EMP-27.
    @PutMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public RegisterRefundResultsResponse register(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody RegisterRefundResultsRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.register(principal.userId(), incidentId, request);
    }
}
