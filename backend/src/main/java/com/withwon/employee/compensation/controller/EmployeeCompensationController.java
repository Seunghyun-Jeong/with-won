package com.withwon.employee.compensation.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.compensation.service.CompensationCheckItemService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/applications/{applicationId}/compensation")
public class EmployeeCompensationController {

    private final CompensationCheckItemService service;

    public EmployeeCompensationController(CompensationCheckItemService service) {
        this.service = service;
    }

    // EMP-28.
    @GetMapping("/check-items")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public CompensationCheckItemsResponse getCheckItems(Authentication authentication, @PathVariable Long applicationId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.get(principal.userId(), applicationId);
    }
}
