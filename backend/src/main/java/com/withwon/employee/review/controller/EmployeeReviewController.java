package com.withwon.employee.review.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.review.service.EmployeeReviewService;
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
public class EmployeeReviewController {

    private final EmployeeReviewService service;

    public EmployeeReviewController(EmployeeReviewService service) {
        this.service = service;
    }

    @PostMapping("/incidents/{incidentId}/review-actions")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ReviewActionResponse save(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody ReviewActionRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.save(principal.userId(), incidentId, request);
    }
}
