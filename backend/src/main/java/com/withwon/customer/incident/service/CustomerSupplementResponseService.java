package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.withwon.customer.incident.controller.SupplementResponseConflictException;
import com.withwon.customer.incident.controller.SupplementResponseRequest;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestNotFoundException;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.supplement.SupplementResponse;
import com.withwon.domain.supplement.SupplementResponseRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

@Service
public class CustomerSupplementResponseService {

    private final SupplementRequestRepository requestRepository;
    private final SupplementResponseRepository responseRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final ApplicationFormVersionRepository formVersionRepository;
    private final ApplicationRepository applicationRepository;
    private final ObjectMapper objectMapper;

    public CustomerSupplementResponseService(SupplementRequestRepository requestRepository,
                                             SupplementResponseRepository responseRepository,
                                             EvidenceVersionRepository evidenceVersionRepository,
                                             ApplicationFormVersionRepository formVersionRepository,
                                             ApplicationRepository applicationRepository,
                                             ObjectMapper objectMapper) {
        this.requestRepository = requestRepository;
        this.responseRepository = responseRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.formVersionRepository = formVersionRepository;
        this.applicationRepository = applicationRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public SubmissionResult submitWithResult(Long customerId, Long supplementRequestId,
                                             SupplementResponseRequest request, String idempotencyKey) {
        SupplementRequest supplementRequest = requestRepository
                .findByIdAndIncident_Customer_Id(supplementRequestId, customerId)
                .orElseThrow(SupplementRequestNotFoundException::new);
        return submitInternal(customerId, supplementRequest, request, idempotencyKey);
    }

    /** Keeps the legacy incident-scoped controller source-compatible during contract migration. */
    @Transactional
    public SupplementResponse submit(Long customerId, Long incidentId, Long supplementRequestId,
                                     SupplementResponseRequest request, String idempotencyKey) {
        SupplementRequest supplementRequest = requestRepository
                .findByIdAndIncident_IdAndIncident_Customer_Id(supplementRequestId, incidentId, customerId)
                .orElseThrow(SupplementRequestNotFoundException::new);
        return submitInternal(customerId, supplementRequest, request, idempotencyKey).response();
    }

    private SubmissionResult submitInternal(Long customerId, SupplementRequest supplementRequest,
                                            SupplementResponseRequest request, String idempotencyKey) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        validateVersion(request, supplementRequest);
        List<Long> evidenceIds = normalizedIds(request.evidenceVersionIds(), "evidenceVersionIds");
        List<SupplementResponseRequest.ApplicationUpdate> updates =
                request.applicationUpdates() == null ? List.of() : request.applicationUpdates();
        validateUpdates(updates);
        String requestHash = hashRequest(request, updates, evidenceIds);

        var existing = responseRepository.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!requestHash.equals(existing.get().getRequestHash())) {
                throw new SupplementResponseConflictException();
            }
            return new SubmissionResult(existing.get(), readIds(existing.get().getFormVersionIds()),
                    supplementRequest.getIncidentVersion());
        }

        long evidenceCount = evidenceVersionRepository
                .countByIdInAndEvidenceFile_Incident_IdAndEvidenceFile_Incident_Customer_Id(
                        evidenceIds, supplementRequest.getIncidentId(), customerId);
        if (evidenceCount != evidenceIds.size()) {
            throw new IllegalArgumentException("evidenceVersionIds must belong to the customer incident.");
        }

        LocalDateTime submittedAt = LocalDateTime.now();
        List<Long> newFormVersionIds = new ArrayList<>();
        for (var update : updates) {
            Application application = applicationRepository
                    .findByIdAndIncident_Id(update.applicationId(), supplementRequest.getIncidentId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "applicationId must belong to the customer incident."));
            ApplicationFormVersion latest = formVersionRepository
                    .findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Each application update requires an existing form version."));
            String mergedFormData = mergeFormData(latest.getFormData(), update.compensationForm());
            ApplicationFormVersion submitted = formVersionRepository.save(new ApplicationFormVersion(
                    application, latest.getVersionNo() + 1, "SUBMITTED", mergedFormData,
                    latest.getSchemaVersion()));
            submitted.markSubmitted(submittedAt);
            newFormVersionIds.add(submitted.getId());
        }

        SupplementResponse response = responseRepository.save(new SupplementResponse(
                supplementRequest, customerId, request.message(), toJson(evidenceIds),
                toJson(newFormVersionIds), submittedAt, idempotencyKey, requestHash));
        return new SubmissionResult(response, newFormVersionIds, supplementRequest.getIncidentVersion());
    }

    private void validateVersion(SupplementResponseRequest request, SupplementRequest supplementRequest) {
        if (request.version() == null || !request.version().equals(supplementRequest.getIncidentVersion())) {
            throw new IllegalArgumentException("Incident version is stale.");
        }
    }

    private void validateUpdates(List<SupplementResponseRequest.ApplicationUpdate> updates) {
        if (updates.isEmpty()) {
            throw new IllegalArgumentException("applicationUpdates must contain at least one application update.");
        }
        if (updates.stream().anyMatch(update -> update == null || update.applicationId() == null
                || update.applicationId() < 1 || update.compensationForm() == null)) {
            throw new IllegalArgumentException(
                    "Each application update requires a positive applicationId and a CUS-04 compensationForm.");
        }
        List<Long> ids = updates.stream().map(SupplementResponseRequest.ApplicationUpdate::applicationId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("applicationUpdates must not contain duplicate applicationId values.");
        }
    }

    private String mergeFormData(String currentFormData,
                                 com.withwon.customer.incident.controller.ReliefApplicationFormRequest update) {
        try {
            JsonNode current = objectMapper.readTree(currentFormData);
            if (!(current instanceof ObjectNode currentObject)) {
                throw new IllegalArgumentException("Existing application form must be a JSON object.");
            }
            JsonNode updateNode = objectMapper.valueToTree(update);
            if (!(updateNode instanceof ObjectNode updateObject)) {
                throw new IllegalArgumentException("Application form update must be a JSON object.");
            }
            deepMerge(currentObject, updateObject);
            return objectMapper.writeValueAsString(currentObject);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Application form update must be valid JSON.", exception);
        }
    }

    private void deepMerge(ObjectNode target, JsonNode source) {
        source.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                return;
            }
            JsonNode existing = target.get(entry.getKey());
            if (value.isObject() && existing != null && existing.isObject()) {
                deepMerge((ObjectNode) existing, value);
            } else {
                target.set(entry.getKey(), value);
            }
        });
    }

        }
    }

    private void validateUpdates(List<SupplementResponseRequest.ApplicationUpdate> updates) {
        if (updates.isEmpty()) {
            throw new IllegalArgumentException("applicationUpdates must contain at least one application update.");
        }
        if (updates.stream().anyMatch(update -> update == null || update.applicationId() == null
                || update.applicationId() < 1 || update.compensationForm() == null
                || !update.compensationForm().isObject())) {
            throw new IllegalArgumentException(
                    "Each application update requires a positive applicationId and a JSON object compensationForm.");
        }
        List<Long> ids = updates.stream().map(SupplementResponseRequest.ApplicationUpdate::applicationId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("applicationUpdates must not contain duplicate applicationId values.");
        }
    }

    private String mergeFormData(String currentFormData, JsonNode update) {
        try {
            JsonNode current = objectMapper.readTree(currentFormData);
            if (!(current instanceof ObjectNode currentObject)) {
                throw new IllegalArgumentException("Existing application form must be a JSON object.");
            }
            deepMerge(currentObject, update);
            return objectMapper.writeValueAsString(currentObject);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Application form update must be valid JSON.", exception);
        }
    }

    private void deepMerge(ObjectNode target, JsonNode source) {
        source.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            JsonNode existing = target.get(entry.getKey());
            if (value.isObject() && existing != null && existing.isObject()) {
                deepMerge((ObjectNode) existing, value);
            } else {
                target.set(entry.getKey(), value);
            }
        });
    }

        SupplementResponse response = responseRepository.save(new SupplementResponse(
                supplementRequest, customerId, request.message(), toJson(evidenceIds),
                toJson(newFormVersionIds), submittedAt, idempotencyKey, requestHash));
        return new SubmissionResult(response, newFormVersionIds, supplementRequest.getIncidentVersion());
    }

    private void validateVersion(SupplementResponseRequest request, SupplementRequest supplementRequest) {
        if (request.version() == null || !request.version().equals(supplementRequest.getIncidentVersion())) {
            throw new IllegalArgumentException("Incident version is stale.");
        }
    }

    private void validateUpdates(List<SupplementResponseRequest.ApplicationUpdate> updates) {
        if (updates.stream().anyMatch(update -> update == null || update.applicationId() == null
                || update.applicationId() < 1 || update.compensationForm() == null
                || !update.compensationForm().isObject())) {
            throw new IllegalArgumentException(
                    "Each application update requires a positive applicationId and a JSON object compensationForm.");
        }
        List<Long> ids = updates.stream().map(SupplementResponseRequest.ApplicationUpdate::applicationId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("applicationUpdates must not contain duplicate applicationId values.");
        }
    }

    private String mergeFormData(String currentFormData, JsonNode update) {
        try {
            JsonNode current = objectMapper.readTree(currentFormData);
            if (!(current instanceof ObjectNode currentObject)) {
                throw new IllegalArgumentException("Existing application form must be a JSON object.");
            }
            deepMerge(currentObject, update);
            return objectMapper.writeValueAsString(currentObject);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Application form update must be valid JSON.", exception);
        }
    }

    private void deepMerge(ObjectNode target, JsonNode source) {
        source.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            JsonNode existing = target.get(entry.getKey());
            if (value.isObject() && existing != null && existing.isObject()) {
                deepMerge((ObjectNode) existing, value);
            } else {
                target.set(entry.getKey(), value);
            }
        });
    }

    private String hashRequest(SupplementResponseRequest request,
                               List<SupplementResponseRequest.ApplicationUpdate> updates,
                               List<Long> evidenceIds) {
        try {
            String value = request.version() + "\n" + request.message() + "\n"
                    + objectMapper.writeValueAsString(updates) + "\n" + evidenceIds;
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) result.append(String.format("%02x", item));
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalArgumentException("Could not hash supplement response.", exception);
        }
    }

    private List<Long> normalizedIds(List<Long> ids, String fieldName) {
        if (ids == null) return List.of();
        if (ids.stream().anyMatch(id -> id == null || id < 1)) {
            throw new IllegalArgumentException(fieldName + " must contain positive IDs.");
        }
        List<Long> normalized = new ArrayList<>(ids);
        normalized.sort(Long::compareTo);
        if (new HashSet<>(normalized).size() != normalized.size()) {
            throw new IllegalArgumentException(fieldName + " must not contain duplicates.");
        }
        return normalized;
    }

    private String toJson(Collection<Long> ids) {
        return ids.stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private List<Long> readIds(String json) {
        try {
            if (json == null || json.isBlank()) return List.of();
            return objectMapper.readerForListOf(Long.class).readValue(json);
        } catch (Exception exception) {
            throw new IllegalStateException("Stored form version IDs are invalid.", exception);
        }
    }

    public record SubmissionResult(SupplementResponse response, List<Long> newFormVersionIds, Long version) {
    }
}
