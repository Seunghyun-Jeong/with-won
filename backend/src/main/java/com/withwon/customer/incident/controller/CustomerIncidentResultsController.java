package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
public class CustomerIncidentResultsController {
    private final IncidentRepository incidents;
    private final ApplicationRepository applications;
    private final DecisionRepository decisions;

    public CustomerIncidentResultsController(IncidentRepository incidents, ApplicationRepository applications,
                                             DecisionRepository decisions) {
        this.incidents = incidents;
        this.applications = applications;
        this.decisions = decisions;
    }

    @GetMapping("/api/v1/customer/incidents/{incidentId}/results")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Transactional(readOnly = true)
    public List<Outcome> results(Authentication authentication, @PathVariable Long incidentId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        incidents.findByIdAndCustomer_Id(incidentId, principal.userId()).orElseThrow(IncidentNotFoundException::new);
        return applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(application -> application.isTerminal())
                .flatMap(application -> decisions.findAllByApplication_IdOrderByVersionNoDesc(application.getId())
                        .stream().limit(1).map(decision -> new Outcome(application.getId(), application.getApplicationType(),
                                application.getStatus(), decision.getNoticeText(), decision.getAmount())))
                .toList();
    }

    public record Outcome(Long applicationId, String applicationType, String status,
                          String message, BigDecimal amount) {}
}
