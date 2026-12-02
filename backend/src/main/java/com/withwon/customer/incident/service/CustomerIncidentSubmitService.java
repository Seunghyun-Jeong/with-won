package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.incident.controller.SubmitIncidentResponse;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

@Service
public class CustomerIncidentSubmitService {
    private static final String RECIPIENT_FINANCIAL_COMPANY = "우리은행";

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationFormVersionRepository formVersionRepository;
    private final EvidenceFileRepository evidenceFileRepository;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                         ApplicationRepository applicationRepository,
                                         ApplicationFormVersionRepository formVersionRepository,
                                         EvidenceFileRepository evidenceFileRepository) {
        this(incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository, Clock.systemUTC());
    }

    CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                  ApplicationRepository applicationRepository,
                                  ApplicationFormVersionRepository formVersionRepository,
                                  EvidenceFileRepository evidenceFileRepository,
                                  Clock clock) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.formVersionRepository = formVersionRepository;
        this.evidenceFileRepository = evidenceFileRepository;
        this.clock = clock;
    }

    @Transactional
    public SubmitIncidentResponse submit(Long customerId, Long incidentId,
                                         SubmitIncidentRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        Incident incident = incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                .orElseThrow(IncidentNotFoundException::new);
        if (!request.version().equals(incident.getVersion())) {
            throw new IncidentVersionConflictException();
        }
        if (!evidenceFileRepository.existsByIncident_IdAndDocumentType(incidentId, DocumentType.PRIVACY_CONSENT.name())) {
            throw new IllegalArgumentException("PRIVACY_CONSENT file must be uploaded before submission.");
        }
        if (request.applicationIds().isEmpty()
                || new HashSet<>(request.applicationIds()).size() != request.applicationIds().size()) {
            throw new IllegalArgumentException("applicationIds must contain unique values.");
        }

        List<Application> applications = applicationRepository.findAllByIncident_IdOrderByIdAsc(incidentId);
        List<Application> selected = applications.stream()
                .filter(application -> request.applicationIds().contains(application.getId()))
                .toList();
        if (selected.size() != request.applicationIds().size()) {
            throw new IllegalArgumentException("All applicationIds must belong to the incident.");
        }
        if (selected.stream().anyMatch(application -> !"DRAFT".equals(application.getStatus()))) {
            throw new IllegalArgumentException("Only DRAFT applications can be submitted.");
        }

        String requestHash = request.applicationIds().stream().sorted()
                .map(String::valueOf).reduce((left, right) -> left + "\n" + right).orElseThrow();
        List<Application> previous = applicationRepository.findAllBySubmitKey(idempotencyKey);
        if (!previous.isEmpty()) {
            if (previous.stream().anyMatch(application -> !requestHash.equals(application.getSubmitRequestHash()))) {
                throw new IllegalArgumentException("Idempotency-Key was already used for another request.");
            }
            return new SubmitIncidentResponse(incident.getIncidentNumber(),
                    previous.stream().map(Application::getId).toList(), incident.getSubmittedAt(), null,
                    incident.getVersion());
        }

        LocalDateTime submittedAt = LocalDateTime.now(clock);
        for (Application application : selected) {
            ApplicationFormVersion draft = formVersionRepository
                    .findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Each application requires a saved form."));
            validateRequiredFormFields(draft.getFormData());
            int nextVersion = draft.getVersionNo() + 1;
            ApplicationFormVersion submitted = formVersionRepository.save(new ApplicationFormVersion(
                    application, nextVersion, "SUBMITTED",
                    withSubmissionMetadata(draft.getFormData(), incident, submittedAt),
                    draft.getSchemaVersion()));
            submitted.markSubmitted(submittedAt);
            application.submit(submittedAt, idempotencyKey, requestHash);
        }
        incident.submit(submittedAt);
        return new SubmitIncidentResponse(incident.getIncidentNumber(), selected.stream()
                .map(Application::getId).toList(), submittedAt, null, incident.getVersion());
    }

    private String withSubmissionMetadata(String formData, Incident incident, LocalDateTime submittedAt) {
        try {
            JsonNode parsed = objectMapper.readTree(formData);
            if (!(parsed instanceof ObjectNode form)) {
                throw new IllegalArgumentException("Application form data must be a JSON object.");
            }
            String submissionDate = submittedAt.toLocalDate().toString();
            form.put("recipientFinancialCompany", RECIPIENT_FINANCIAL_COMPANY);
            form.put("receiptNumber", incident.getIncidentNumber());
            form.put("receiptDate", submissionDate);
            form.put("applicationDate", submissionDate);
            return objectMapper.writeValueAsString(form);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not prepare submitted application form.", e);
        }
    }

    private void validateRequiredFormFields(String formData) {
        try {
            JsonNode form = objectMapper.readTree(formData);
            requireNonEmptyArray(form, "victimAccountTransfers");
            requireNonEmptyArray(form, "fraudAccountDeposits");
            requireObject(form, "refundAssetAccount");
            requireText(form, "applicationReason");
            requireText(form, "refundAccountNumber");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Application form data must be valid JSON.", e);
        }
    }

    private void requireNonEmptyArray(JsonNode form, String fieldName) {
        JsonNode value = form == null ? null : form.get(fieldName);
        if (value == null || !value.isArray() || value.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must contain at least one entry.");
        }
    }

    private void requireObject(JsonNode form, String fieldName) {
        JsonNode value = form == null ? null : form.get(fieldName);
        if (value == null || !value.isObject()) {
            throw new IllegalArgumentException(fieldName + " must be provided.");
        }
    }

    private void requireText(JsonNode form, String fieldName) {
        JsonNode value = form == null ? null : form.get(fieldName);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
    }
}
