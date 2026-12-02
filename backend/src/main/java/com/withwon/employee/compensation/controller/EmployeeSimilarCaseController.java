package com.withwon.employee.compensation.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.compensation.service.SimilarCaseService;
import com.withwon.employee.compensation.service.SimilarCaseService.SimilarCases;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee")
public class EmployeeSimilarCaseController {

    private final SimilarCaseService service;

    public EmployeeSimilarCaseController(SimilarCaseService service) {
        this.service = service;
    }

    @GetMapping("/incidents/{incidentId}/similar-cases")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public SimilarCases get(Authentication authentication, @PathVariable Long incidentId) {
        return service.find(((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId(), incidentId);
    }
}
