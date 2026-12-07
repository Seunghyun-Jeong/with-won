package com.withwon.customer.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CustomerApplicationPreviewController {
    private final CustomerApplicationPreviewService service;

    public CustomerApplicationPreviewController(CustomerApplicationPreviewService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/customer/incidents/{incidentId}/evidences/application-preview")
    @PreAuthorize("hasRole('CUSTOMER')")
    public CustomerApplicationPreviewService.Preview prepare(Authentication authentication, @PathVariable long incidentId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.prepare(principal.userId(), incidentId);
    }
}
