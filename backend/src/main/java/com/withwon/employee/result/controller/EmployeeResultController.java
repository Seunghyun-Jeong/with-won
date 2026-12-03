package com.withwon.employee.result.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.result.service.DecisionRevisionService;
import com.withwon.employee.result.service.DecisionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/applications/{applicationId}")
public class EmployeeResultController {

    private final DecisionService service;
    private final DecisionRevisionService revisionService;

    public EmployeeResultController(DecisionService service, DecisionRevisionService revisionService) {
        this.service = service;
        this.revisionService = revisionService;
    }

    // EMP-32.
    @PostMapping("/decision")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public DecisionResponse decide(Authentication authentication, @PathVariable Long applicationId,
            @RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody DecisionRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.decide(principal.userId(), applicationId, request, idempotencyKey);
    }

    // EMP-36.
    @PostMapping("/decision-revisions")
    @PreAuthorize("hasRole('EMPLOYEE')")
    @ResponseStatus(HttpStatus.CREATED)
    public DecisionRevisionResponse revise(Authentication authentication, @PathVariable Long applicationId,
            @RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody DecisionRevisionRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return revisionService.revise(principal.userId(), applicationId, request, idempotencyKey);
    }
}
