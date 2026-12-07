package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.incident.controller.SubmitIncidentResponse;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.checkitem.CheckItemRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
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
import java.util.Set;

@Service
public class CustomerIncidentSubmitService {
    private static final String RECIPIENT_FINANCIAL_COMPANY = "우리은행";

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationFormVersionRepository formVersionRepository;
    private final EvidenceFileRepository evidenceFileRepository;
    private final ApplicationConsentRepository consents;
    private final UploadPrecheckQueryService prechecks;
    private final CheckItemRepository checkItems;
    private final CustomerApplicationProperties config;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                         ApplicationRepository applicationRepository,
                                         ApplicationFormVersionRepository formVersionRepository,
                                         EvidenceFileRepository evidenceFileRepository,
                                         ApplicationConsentRepository consents, UploadPrecheckQueryService prechecks,
                                         CheckItemRepository checkItems, CustomerApplicationProperties config) {
        this(incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository, consents,
                prechecks, checkItems, config, Clock.systemUTC());
    }

    CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                  ApplicationRepository applicationRepository,
                                  ApplicationFormVersionRepository formVersionRepository,
                                  EvidenceFileRepository evidenceFileRepository,
                                  Clock clock) {
        this(incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository, null,
                null, null, null, clock);
    }

    private CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                  ApplicationRepository applicationRepository,
                                  ApplicationFormVersionRepository formVersionRepository,
                                  EvidenceFileRepository evidenceFileRepository,
                                  ApplicationConsentRepository consents, UploadPrecheckQueryService prechecks,
                                  CheckItemRepository checkItems, CustomerApplicationProperties config, Clock clock) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.formVersionRepository = formVersionRepository;
        this.evidenceFileRepository = evidenceFileRepository;
        this.consents = consents;
        this.prechecks = prechecks;
        this.checkItems = checkItems;
        this.config = config;
        this.clock = clock;
    }

    @Transactional
    public SubmitIncidentResponse submit(Long customerId, Long incidentId,
                                         SubmitIncidentRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        var lookup = consents == null ? incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                : incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId);
        Incident incident = lookup
                .orElseThrow(IncidentNotFoundException::new);
        if (request.applicationIds().isEmpty()
                || request.applicationIds().stream().anyMatch(id -> id == null || id < 1)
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
        String requestHash = request.applicationIds().stream().sorted()
                .map(String::valueOf).reduce((left, right) -> left + "\n" + right).orElseThrow();
        List<Application> previous = applicationRepository.findAllBySubmitKey(idempotencyKey);
        if (!previous.isEmpty()) {
            if (!new HashSet<>(previous.stream().map(Application::getId).toList()).equals(new HashSet<>(request.applicationIds()))
                    || previous.stream().anyMatch(application -> !requestHash.equals(application.getSubmitRequestHash()))) {
                throw new IllegalArgumentException("Idempotency-Key was already used for another request.");
            }
            return new SubmitIncidentResponse(incident.getIncidentNumber(),
                    previous.stream().map(Application::getId).toList(), incident.getSubmittedAt(), null,
                    incident.getVersion());
        }

        if (!request.version().equals(incident.getVersion())) throw new IncidentVersionConflictException();
        if (selected.stream().anyMatch(application -> !"DRAFT".equals(application.getStatus()))) {
            throw new IllegalArgumentException("Only DRAFT applications can be submitted.");
        }
        CustomerConsentPolicy submissionPolicy = null;
        if (request.submissionConsent() != null && consents != null) {
            if (!request.submissionConsent().agreed()
                    || !consents.existsByIncident_IdAndConsentType(incidentId, CustomerConsentPolicy.PRIVACY)
                    || !consents.existsByIncident_IdAndConsentType(incidentId, CustomerConsentPolicy.EXTERNAL_AI)) {
                throw new IllegalArgumentException("Privacy, external AI and submission consents are required.");
            }
            submissionPolicy = CustomerConsentPolicy.require(CustomerConsentPolicy.SUBMISSION, request.submissionConsent().consentVersion());
            for (var document : List.of(DocumentType.RELIEF_APPLICATION, DocumentType.ID_CARD, DocumentType.INCIDENT_CONFIRMATION)) {
                if (!evidenceFileRepository.existsByIncident_IdAndDocumentType(incidentId, document.name())) {
                    throw new IllegalArgumentException("Required evidence is missing: " + document.name());
                }
            }
        } else if (!evidenceFileRepository.existsByIncident_IdAndDocumentType(incidentId, DocumentType.PRIVACY_CONSENT.name())) {
            throw new IllegalArgumentException("Submission consent is required.");
        }

        LocalDateTime submittedAt = LocalDateTime.now(clock);
        for (Application application : selected) {
            ApplicationFormVersion draft = formVersionRepository
                    .findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Each application requires a saved form."));
            JsonNode form = validateRequiredFormFields(draft.getFormData(), application.getApplicationType());
            if (submissionPolicy != null && incident.isDraft() && application == selected.getFirst()) {
                var report = prechecks.read(customerId, incidentId);
                if (!(usesUploadedDocuments(form) ? report.canProceedWithVariants() : report.canProceed())) {
                    throw new IllegalArgumentException("Evidence precheck must be completed before submission.");
                }
            }
            if (submissionPolicy != null && "COMPENSATION".equals(application.getApplicationType())) {
                validateCompensation(draft.getSchemaVersion(), form);
            }
            int nextVersion = draft.getVersionNo() + 1;
            ApplicationFormVersion submitted = formVersionRepository.save(new ApplicationFormVersion(
                    application, nextVersion, "SUBMITTED",
                    withSubmissionMetadata(draft.getFormData(), incident, submittedAt),
                    draft.getSchemaVersion()));
            submitted.markSubmitted(submittedAt);
            if (submissionPolicy != null) {
                var agreement = new ApplicationConsent(incident, submissionPolicy.consentType(),
                        submissionPolicy.consentVersion(), submittedAt, submissionPolicy.content());
                agreement.attach(application, submitted);
                consents.save(agreement);
            }
            application.submit(submittedAt, idempotencyKey, requestHash);
        }
        if (incident.isDraft() || consents == null) incident.submit(submittedAt);
        if (consents != null) incidentRepository.flush();
        return new SubmitIncidentResponse(incident.getIncidentNumber(), selected.stream()
                .map(Application::getId).toList(), submittedAt, null, incident.getVersion());
    }

    private void validateCompensation(String schemaVersion, JsonNode form) {
        if (!config.getSchemaVersion().equals(schemaVersion)) {
            throw new IllegalArgumentException("Please use the current compensation questionnaire.");
        }
        JsonNode compensation = form.path("compensationForm");
        if (usesUploadedDocuments(form)) {
            requireNonEmptyArray(compensation, "evidenceTransfers");
            validateQuestionnaire(compensation.path("questionnaire"));
            return;
        }
        requireText(compensation, "firstRecognizedAt");
        for (var item : checkItems.findEnabledConfigItems(schemaVersion)) {
            if (Boolean.TRUE.equals(item.getRequired())) requireText(form, item.getItemCode());
        }
    }

    private void validateQuestionnaire(JsonNode questionnaire) {
        var questions = Set.of("executed", "approved", "openedLink", "remoteApp", "sharedAccess",
                "savedCredentials", "screenLock", "bankWarning", "priorApplication", "dispute");
        var answers = Set.of("YES", "NO", "UNKNOWN", "NA");
        if (!questionnaire.isObject() || questionnaire.size() != questions.size()
                || questions.stream().anyMatch(key -> !answers.contains(questionnaire.path(key).asText()))) {
            throw new IllegalArgumentException("Each WithWon questionnaire question requires one valid answer.");
        }
        if (!"NO".equals(questionnaire.path("executed").asText())
                || !"NO".equals(questionnaire.path("approved").asText())) {
            throw new IllegalArgumentException("The WithWon form requires an unauthorized transfer.");
        }
    }
    private String withSubmissionMetadata(String formData, Incident incident, LocalDateTime submittedAt) {
        try {
            JsonNode parsed = objectMapper.readTree(formData);
            if (!(parsed instanceof ObjectNode form)) {
                throw new IllegalArgumentException("Application form data must be a JSON object.");
            }
            String submissionDate = submittedAt.toLocalDate().toString();
            form.remove("customerDraft");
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

    private static boolean usesUploadedDocuments(JsonNode form) {
        return "EVIDENCE_ONLY".equals(form.path("transactionSelectionMode").asText())
                || form.path("customerDraft").path("evidenceIntake").asBoolean();
    }

    private JsonNode validateRequiredFormFields(String formData, String applicationType) {
        try {
            JsonNode form = objectMapper.readTree(formData);
            if (form == null || !"EVIDENCE_ONLY".equals(form.path("transactionSelectionMode").asText())) {
                requireNonEmptyArray(form, "victimAccountTransfers");
                requireNonEmptyArray(form, "fraudAccountDeposits");
            }
            if (!usesUploadedDocuments(form) || "REFUND".equals(applicationType)) {
                requireObject(form, "refundAssetAccount");
                requireText(form, "refundAccountNumber");
            }
            requireText(form, "applicationReason");
            return form;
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
