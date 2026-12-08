package com.withwon.employee.result.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.result.service.ApplicationProgressService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee")
public class EmployeeApplicationProgressController {

    private final ApplicationProgressService service;

    public EmployeeApplicationProgressController(ApplicationProgressService service) {
        this.service = service;
    }

    @PostMapping("/incidents/{incidentId}/refund-results/complete")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ApplicationProgressResponse completeRefund(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody ApplicationProgressRequest request) {
        return service.completeRefund(employeeId(authentication), incidentId, request.version());
    }

    @PostMapping("/applications/{applicationId}/payout/queue")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ApplicationProgressResponse queuePayout(Authentication authentication, @PathVariable Long applicationId,
            @Valid @RequestBody ApplicationProgressRequest request) {
        return service.queuePayout(employeeId(authentication), applicationId, request.version());
    }

    @PostMapping("/applications/{applicationId}/payout/complete")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ApplicationProgressResponse completePayout(Authentication authentication, @PathVariable Long applicationId,
            @Valid @RequestBody ApplicationProgressRequest request) {
        return service.completePayout(employeeId(authentication), applicationId, request.version());
    }

    private Long employeeId(Authentication authentication) {
        return ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
    }
}
