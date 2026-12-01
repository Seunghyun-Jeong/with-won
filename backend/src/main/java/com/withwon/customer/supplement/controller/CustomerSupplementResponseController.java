package com.withwon.customer.supplement.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.controller.SupplementResponseRequest;
import com.withwon.customer.incident.controller.SupplementResponseResult;
import com.withwon.customer.incident.service.CustomerSupplementResponseService;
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
@RequestMapping("/api/v1/customer/supplement-requests")
public class CustomerSupplementResponseController {

    private final CustomerSupplementResponseService supplementResponseService;

    public CustomerSupplementResponseController(CustomerSupplementResponseService supplementResponseService) {
        this.supplementResponseService = supplementResponseService;
    }

    @PostMapping("/{supplementRequestId}/submissions")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<SupplementResponseResult> submit(
            Authentication authentication,
            @PathVariable Long supplementRequestId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody SupplementResponseRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var response = supplementResponseService.submitWithResult(
                principal.userId(), supplementRequestId, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(SupplementResponseResult.from(response));
    }
}
