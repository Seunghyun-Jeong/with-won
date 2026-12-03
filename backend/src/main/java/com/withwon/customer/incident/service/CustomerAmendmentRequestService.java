package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class CustomerAmendmentRequestService {

    private static final Set<String> ALLOWED_TYPES =
            Set.of("CORRECT", "ADD_TRANSACTION", "REPLACE", "WITHDRAW");

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final AmendmentRequestRepository amendmentRequestRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final ObjectMapper objectMapper;

    public CustomerAmendmentRequestService(IncidentRepository incidentRepository,
                                           ApplicationRepository applicationRepository,
                                           AmendmentRequestRepository amendmentRequestRepository,
                                           EvidenceVersionRepository evidenceVersionRepository,
                                           ObjectMapper objectMapper) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.amendmentRequestRepository = amendmentRequestRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AmendmentRequest request(Long customerId, Long incidentId,
                                    CustomerAmendmentRequest request, String idempotencyKey) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        validate(request);
        var incident = incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId)
                .orElseThrow(IncidentNotFoundException::new);
        if (incident.isDraft()) throw new DraftUpdateNotAllowedException();
        String requestHash = hash(request);
        var existing = amendmentRequestRepository.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!incidentId.equals(existing.get().getIncident().getId())
                    || !requestHash.equals(existing.get().getRequestHash())) {
                throw new IllegalArgumentException("Idempotency-Key was already used for another request.");
            }
            return existing.get();
        }

        if (!request.version().equals(incident.getVersion())) {
            throw new IncidentVersionConflictException();
        }
        List<Application> loadedApplications = applicationRepository.findAllByIdInAndIncident_Id(
                request.applicationIds(), incidentId);
        if (loadedApplications.size() != request.applicationIds().size()
                || loadedApplications.stream().anyMatch(application -> "DRAFT".equals(application.getStatus()))) {
            throw new IllegalArgumentException("applicationIds must belong to the incident.");
        }
        List<Application> applications = request.applicationIds().stream()
                .map(id -> loadedApplications.stream()
                        .filter(application -> application.getId().equals(id))
                        .findFirst()
                        .orElseThrow())
                .toList();
        if (!request.evidenceVersionIds().isEmpty()
                && evidenceVersionRepository.countByIdInAndEvidenceFile_Incident_IdAndEvidenceFile_Incident_Customer_Id(
                request.evidenceVersionIds(), incidentId, customerId) != request.evidenceVersionIds().size()) {
            throw new IllegalArgumentException("evidenceVersionIds must belong to the customer incident.");
        }
        try {
            var storedChanges = objectMapper.createObjectNode();
            storedChanges.set("changes", objectMapper.valueToTree(request.changes()));
            storedChanges.set("evidenceVersionIds", objectMapper.valueToTree(request.evidenceVersionIds()));
            return amendmentRequestRepository.save(new AmendmentRequest(
                    incident, applications, customerId, request.amendmentType(), "REQUESTED",
                    request.reason(), objectMapper.writeValueAsString(storedChanges),
                    idempotencyKey, requestHash));
        } catch (Exception exception) {
            throw new IllegalArgumentException("changeData must be valid JSON.", exception);
        }
    }

    private void validate(CustomerAmendmentRequest request) {
        if (request.version() == null || request.version() < 0) {
            throw new IllegalArgumentException("version must be non-negative.");
        }
        if (!ALLOWED_TYPES.contains(request.amendmentType())) {
            throw new IllegalArgumentException("amendmentType is not supported.");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException("reason must not be blank.");
        }
        if (request.applicationIds() == null || request.applicationIds().isEmpty()
                || request.applicationIds().stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalArgumentException("applicationIds must contain positive IDs.");
        }
        if (request.changes() == null) {
            throw new IllegalArgumentException("changes must be a JSON object.");
        }
        if (request.evidenceVersionIds() == null) {
            throw new IllegalArgumentException("evidenceVersionIds must not be null.");
        }
        if (request.evidenceVersionIds().stream().anyMatch(id -> id == null || id <= 0)
                || new HashSet<>(request.evidenceVersionIds()).size() != request.evidenceVersionIds().size()) {
            throw new IllegalArgumentException("evidenceVersionIds must contain unique positive IDs.");
        }
    }

    private String hash(CustomerAmendmentRequest request) {
        try {
            String value = request.version() + "\n" + request.applicationIds() + "\n"
                    + request.amendmentType() + "\n" + request.reason() + "\n"
                    + objectMapper.writeValueAsString(request.changes()) + "\n"
                    + request.evidenceVersionIds();
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) result.append(String.format("%02x", item));
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalArgumentException("Could not hash amendment request.", exception);
        }
    }
}
