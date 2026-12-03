package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/customer/incidents/{incidentId}/consents")
public class CustomerConsentController {
    private final IncidentRepository incidents;
    private final ApplicationConsentRepository consents;

    public CustomerConsentController(IncidentRepository incidents, ApplicationConsentRepository consents) {
        this.incidents = incidents;
        this.consents = consents;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Response record(Authentication authentication, @PathVariable Long incidentId,
                           @Valid @RequestBody Request request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var incident = incidents.findCustomerIncidentForUpdate(incidentId, principal.userId())
                .orElseThrow(IncidentNotFoundException::new);
        if (!incident.isDraft()) throw new DraftUpdateNotAllowedException();

        var required = Set.of(CustomerConsentPolicy.PRIVACY, CustomerConsentPolicy.EXTERNAL_AI);
        var unique = new HashSet<String>();
        for (var item : request.consents()) {
            if (!item.agreed() || !required.contains(item.consentType()) || !unique.add(item.consentType())) {
                throw new IllegalArgumentException("Both privacy and external AI consent are required.");
            }
            CustomerConsentPolicy.require(item.consentType(), item.consentVersion());
        }
        if (!unique.equals(required)) throw new IllegalArgumentException("Both consents are required.");

        var now = LocalDateTime.now(Clock.systemUTC());
        var existing = consents.findAllByIncident_IdOrderByAgreedAtDesc(incidentId);
        boolean changed = request.consents().stream().anyMatch(item -> existing.stream()
                .noneMatch(old -> old.getConsentType().equals(item.consentType()) && old.getPolicyVersion().equals(item.consentVersion())));
        var saved = request.consents().stream().map(item -> {
            var policy = CustomerConsentPolicy.require(item.consentType(), item.consentVersion());
            return existing.stream().filter(old -> old.getConsentType().equals(policy.consentType())
                            && old.getPolicyVersion().equals(policy.consentVersion())).findFirst()
                    .orElseGet(() -> consents.save(new ApplicationConsent(incident, policy.consentType(),
                            policy.consentVersion(), now, policy.content())));
        }).map(CustomerIncidentConsentResponse::from).toList();
        long version = incident.getVersion();
        if (changed) {
            incidents.advanceCustomerVersion(incidentId);
            version++;
        }
        return new Response(saved, true, saved.stream().map(CustomerIncidentConsentResponse::agreedAt)
                .max(LocalDateTime::compareTo).orElse(now), version);
    }

    public record Request(@NotEmpty List<@NotNull @Valid Consent> consents) {}
    public record Consent(@NotBlank String consentType, @NotBlank String consentVersion, boolean agreed) {}
    public record Response(List<CustomerIncidentConsentResponse> consents, boolean evidenceUploadAvailable,
                           LocalDateTime agreedAt, Long version) {}
}
