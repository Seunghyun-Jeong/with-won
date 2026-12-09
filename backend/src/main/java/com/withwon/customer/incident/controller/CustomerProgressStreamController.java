package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.service.CustomerProgressStreamService;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class CustomerProgressStreamController {
    private final IncidentRepository incidents;
    private final CustomerProgressStreamService stream;

    public CustomerProgressStreamController(IncidentRepository incidents, CustomerProgressStreamService stream) {
        this.incidents = incidents;
        this.stream = stream;
    }

    @GetMapping(value = "/api/v1/customer/incidents/{incidentId}/progress-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<SseEmitter> progressStream(Authentication authentication, @PathVariable Long incidentId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        incidents.findByIdAndCustomer_Id(incidentId, principal.userId()).orElseThrow(IncidentNotFoundException::new);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                // nginx 계열 프록시용. 지금 경로(ALB, Envoy)에는 효과가 없지만 해는 없다.
                .header("X-Accel-Buffering", "no")
                .body(stream.subscribe(incidentId));
    }
}
