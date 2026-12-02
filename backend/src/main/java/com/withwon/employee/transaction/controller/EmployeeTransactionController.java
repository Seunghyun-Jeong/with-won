package com.withwon.employee.transaction.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.transaction.service.TransactionConfirmationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/confirmed-transactions")
public class EmployeeTransactionController {

    private final TransactionConfirmationService service;

    public EmployeeTransactionController(TransactionConfirmationService service) {
        this.service = service;
    }

    // EMP-21.
    @PutMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<ConfirmTransactionsResponse> confirm(
            Authentication authentication,
            @PathVariable Long incidentId,
            @Valid @RequestBody ConfirmTransactionsRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(service.confirm(principal.userId(), incidentId, request));
    }
}
