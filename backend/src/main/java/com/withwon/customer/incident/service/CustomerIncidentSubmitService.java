package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.incident.controller.SubmitIncidentResponse;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import com.withwon.customer.evidence.service.InvalidApplicationDocumentsException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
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
    private final ApplicationConsentRepository consents;
    private final CustomerApplicationProperties config;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                         ApplicationRepository applicationRepository,
                                         ApplicationFormVersionRepository formVersionRepository,
                                         EvidenceFileRepository evidenceFileRepository,
                                         ApplicationConsentRepository consents, CustomerApplicationProperties config) {
        this(incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository, consents,
                config, Clock.systemUTC());
    }

    CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                  ApplicationRepository applicationRepository,
                                  ApplicationFormVersionRepository formVersionRepository,
                                  EvidenceFileRepository evidenceFileRepository,
                                  Clock clock) {
        this(incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository, null, null, clock);
    }

    private CustomerIncidentSubmitService(IncidentRepository incidentRepository,
                                  ApplicationRepository applicationRepository,
                                  ApplicationFormVersionRepository formVersionRepository,
                                  EvidenceFileRepository evidenceFileRepository,
                                  ApplicationConsentRepository consents, CustomerApplicationProperties config,
                                  Clock clock) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.formVersionRepository = formVersionRepository;
        this.evidenceFileRepository = evidenceFileRepository;
        this.consents = consents;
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
        } else if (!evidenceFileRepository.existsByIncident_IdAndDocumentType(incidentId, DocumentType.PRIVACY_CONSENT.name())) {
            throw new IllegalArgumentException("Submission consent is required.");
        }
        boolean initialSubmission = incident.isDraft();
        if (consents != null && initialSubmission) requireAttachedDocuments(incidentId);

        LocalDateTime submittedAt = LocalDateTime.now(clock);
        for (Application application : selected) {
            ApplicationFormVersion draft = formVersionRepository
                    .findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                    .orElse(null);
            ObjectNode form = draft == null ? objectMapper.createObjectNode() : readForm(draft.getFormData());
            if (submissionPolicy == null) {
                if (draft == null) throw new IllegalArgumentException("Each application requires a saved form.");
                validateRequiredFormFields(form);
            }
            String schemaVersion = draft != null ? draft.getSchemaVersion()
                    : "COMPENSATION".equals(application.getApplicationType()) ? config.getSchemaVersion() : "RELIEF_FORM_V1";
            int nextVersion = draft == null ? 1 : draft.getVersionNo() + 1;
            ApplicationFormVersion submitted = formVersionRepository.save(new ApplicationFormVersion(
                    application, nextVersion, "SUBMITTED",
                    withSubmissionMetadata(form, incident, submittedAt), schemaVersion));
            submitted.markSubmitted(submittedAt);
            if (submissionPolicy != null) {
                var agreement = new ApplicationConsent(incident, submissionPolicy.consentType(),
                        submissionPolicy.consentVersion(), submittedAt, submissionPolicy.content());
                agreement.attach(application, submitted);
                consents.save(agreement);
            }
            application.submit(submittedAt, idempotencyKey, requestHash);
        }
        if (initialSubmission || consents == null) incident.submit(submittedAt);
        if (consents != null) {
            if (initialSubmission) incidentRepository.clearSavedCustomerDraft(customerId);
            incidentRepository.flush();
        }
        return new SubmitIncidentResponse(incident.getIncidentNumber(), selected.stream()
                .map(Application::getId).toList(), submittedAt, null, incident.getVersion());
    }

    private void requireAttachedDocuments(Long incidentId) {
        var required = CustomerApplicationPreviewService.REQUIRED_DOCUMENTS;
        var attachments = evidenceFileRepository.findLatestAttachedDocuments(incidentId,
                required.stream().map(DocumentType::name).toList());
        var attachedTypes = attachments.stream()
                .filter(item -> !DocumentType.RELIEF_APPLICATION.name().equals(item.getDocumentType())
                        || !CustomerApplicationPreviewService.isGeneratedRelief(item.getOriginalName()))
                .map(EvidenceFileRepository.AttachedDocument::getDocumentType)
                .toList();
        var missing = required.stream().filter(type -> !attachedTypes.contains(type.name()))
                .map(type -> new InvalidApplicationDocumentsException.Issue(
                        type, null, null, "MISSING_DOCUMENT", "필수 서류를 첨부해 주세요."))
                .toList();
        if (!missing.isEmpty()) throw new InvalidApplicationDocumentsException(missing);
    }

    private String withSubmissionMetadata(ObjectNode form, Incident incident, LocalDateTime submittedAt) {
        try {
            String submissionDate = submittedAt.toLocalDate().toString();
            form.remove("customerDraft");
            form.put("recipientFinancialCompany", RECIPIENT_FINANCIAL_COMPANY);
            form.put("receiptNumber", incident.getIncidentNumber());
            form.put("receiptDate", submissionDate);
            form.put("applicationDate", submissionDate);
            return objectMapper.writeValueAsString(form);
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not prepare submitted application form.", e);
        }
    }

    private static boolean usesUploadedDocuments(JsonNode form) {
        return "EVIDENCE_ONLY".equals(form.path("transactionSelectionMode").asText())
                || form.path("customerDraft").path("evidenceIntake").asBoolean();
    }

    private ObjectNode readForm(String formData) {
        try {
            if (!(objectMapper.readTree(formData) instanceof ObjectNode form)) {
                throw new IllegalArgumentException("Application form data must be a JSON object.");
            }
            return form;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Application form data must be valid JSON.", e);
        }
    }

    private void validateRequiredFormFields(JsonNode form) {
        if (!"EVIDENCE_ONLY".equals(form.path("transactionSelectionMode").asText())) {
            requireNonEmptyArray(form, "victimAccountTransfers");
            requireNonEmptyArray(form, "fraudAccountDeposits");
        }
        if (!usesUploadedDocuments(form)) {
            requireObject(form, "refundAssetAccount");
            requireText(form, "refundAccountNumber");
            requireText(form, "applicationReason");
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
