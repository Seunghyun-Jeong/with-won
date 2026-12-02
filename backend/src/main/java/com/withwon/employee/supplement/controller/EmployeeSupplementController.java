package com.withwon.employee.supplement.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.supplement.service.SupplementRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/supplement-requests")
public class EmployeeSupplementController {

    private final SupplementRequestService service;

    public EmployeeSupplementController(SupplementRequestService service) {
        this.service = service;
    }

    // EMP-23.
    @PostMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<CreateSupplementRequestResponse> create(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateSupplementRequestRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var response = service.create(principal.userId(), incidentId, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
