package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

@Service
public class CustomerAmendmentRequestService {

    private static final Set<String> ALLOWED_TYPES =
            Set.of("CORRECT", "ADD_TRANSACTION", "REPLACE", "WITHDRAW");

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final AmendmentRequestRepository amendmentRequestRepository;
    private final ObjectMapper objectMapper;

    public CustomerAmendmentRequestService(IncidentRepository incidentRepository,
                                           ApplicationRepository applicationRepository,
                                           AmendmentRequestRepository amendmentRequestRepository,
                                           ObjectMapper objectMapper) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.amendmentRequestRepository = amendmentRequestRepository;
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
        String requestHash = hash(request);
        var existing = amendmentRequestRepository.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!requestHash.equals(existing.get().getRequestHash())) {
                throw new IllegalArgumentException("Idempotency-Key was already used for another request.");
            }
            return existing.get();
        }

        var incident = incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                .orElseThrow(IncidentNotFoundException::new);
        if (!request.version().equals(incident.getVersion())) {
            throw new IncidentVersionConflictException();
        }
        Application application = null;
        if (request.applicationId() != null) {
            application = applicationRepository.findByIdAndIncident_Id(request.applicationId(), incidentId)
                    .orElseThrow(() -> new IllegalArgumentException("applicationId must belong to the incident."));
        }
        try {
            return amendmentRequestRepository.save(new AmendmentRequest(
                    incident, application, customerId, request.amendmentType(), "PENDING",
                    request.reason(), objectMapper.writeValueAsString(request.changeData()),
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
        if (request.changeData() == null || !request.changeData().isObject()) {
            throw new IllegalArgumentException("changeData must be a JSON object.");
        }
    }

    private String hash(CustomerAmendmentRequest request) {
        try {
            String value = request.version() + "\n" + request.applicationId() + "\n"
                    + request.amendmentType() + "\n" + request.reason() + "\n"
                    + objectMapper.writeValueAsString(request.changeData());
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
