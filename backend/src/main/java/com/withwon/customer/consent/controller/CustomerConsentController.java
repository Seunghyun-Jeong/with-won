package com.withwon.customer.consent.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.consent.service.CustomerConsentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customer/incidents/{incidentId}/consents")
public class CustomerConsentController {

    private final CustomerConsentService consentService;

    public CustomerConsentController(CustomerConsentService consentService) {
        this.consentService = consentService;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CreateConsentsResponse> create(
            Authentication authentication,
            @PathVariable Long incidentId,
            @Valid @RequestBody CreateConsentsRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CreateConsentsResponse.from(consentService.agree(principal.userId(), incidentId, request)));
    }
}
