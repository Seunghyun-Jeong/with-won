package com.withwon.customer.amendment.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.CustomerAmendmentResponse;
import com.withwon.customer.incident.service.CustomerAmendmentRequestService;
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
@RequestMapping("/api/v1/customer/incidents")
public class CustomerAmendmentController {

    private final CustomerAmendmentRequestService amendmentRequestService;

    public CustomerAmendmentController(CustomerAmendmentRequestService amendmentRequestService) {
        this.amendmentRequestService = amendmentRequestService;
    }

    @PostMapping("/{incidentId}/amendment-requests")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerAmendmentResponse> request(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CustomerAmendmentRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var amendment = amendmentRequestService.request(
                principal.userId(), incidentId, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CustomerAmendmentResponse.from(amendment));
    }
}
