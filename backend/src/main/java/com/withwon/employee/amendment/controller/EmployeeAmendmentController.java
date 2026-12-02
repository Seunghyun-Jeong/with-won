package com.withwon.employee.amendment.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.amendment.service.AmendmentDecisionService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/amendment-requests")
public class EmployeeAmendmentController {

    private final AmendmentDecisionService service;

    public EmployeeAmendmentController(AmendmentDecisionService service) {
        this.service = service;
    }

    // EMP-25.
    @PostMapping("/{requestId}/decision")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public AmendmentDecisionResponse decide(Authentication authentication, @PathVariable Long requestId,
            @Valid @RequestBody AmendmentDecisionRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.decide(principal.userId(), requestId, request);
    }
}
