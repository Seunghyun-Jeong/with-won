package com.withwon.employee.viewgrant.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.viewgrant.dto.ViewGrantRequest;
import com.withwon.employee.viewgrant.dto.ViewGrantResponse;
import com.withwon.employee.viewgrant.service.ViewGrantService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/view-grants")
public class EmployeeViewGrantController {

    private final ViewGrantService service;

    public EmployeeViewGrantController(ViewGrantService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ViewGrantResponse request(Authentication authentication, @PathVariable Long incidentId,
            @RequestBody ViewGrantRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.request(principal.userId(), incidentId, request);
    }
}
