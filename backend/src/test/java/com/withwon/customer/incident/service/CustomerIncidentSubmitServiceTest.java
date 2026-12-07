package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import com.withwon.customer.evidence.service.InvalidApplicationDocumentsException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.argThat;

class CustomerIncidentSubmitServiceTest {
    private static final List<String> REQUIRED_TYPES =
            CustomerApplicationPreviewService.REQUIRED_DOCUMENTS.stream().map(DocumentType::name).toList();

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private ApplicationFormVersionRepository formVersionRepository;
    private EvidenceFileRepository evidenceFileRepository;
    private CustomerIncidentSubmitService service;
    private Incident incident;
    private Application application;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        formVersionRepository = mock(ApplicationFormVersionRepository.class);
        evidenceFileRepository = mock(EvidenceFileRepository.class);
        when(evidenceFileRepository.existsByIncident_IdAndDocumentType(10L, "PRIVACY_CONSENT"))
                .thenReturn(true);
        service = new CustomerIncidentSubmitService(
                incidentRepository, applicationRepository, formVersionRepository, evidenceFileRepository,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        incident = mock(Incident.class);
        application = mock(Application.class);
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(3L);
        when(incident.getIncidentNumber()).thenReturn("INC-10");
        when(application.getId()).thenReturn(20L);
        when(application.getStatus()).thenReturn("DRAFT");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(application));
        when(applicationRepository.findAllBySubmitKey("submit-1")).thenReturn(List.of());
    }

    @Test
    void submitsDraftApplicationWhenConsentFileExists() {
        ApplicationFormVersion draft = mock(ApplicationFormVersion.class);
        ApplicationFormVersion submitted = mock(ApplicationFormVersion.class);
        when(draft.getVersionNo()).thenReturn(1);
        when(draft.getFormData()).thenReturn("{\"victimAccountTransfers\":[{}],\"fraudAccountDeposits\":[{}],\"refundAssetAccount\":{},\"applicationReason\":\"피해 발생\",\"refundAccountNumber\":\"1234567890\"}");
        when(draft.getSchemaVersion()).thenReturn("v1");
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(20L))
                .thenReturn(Optional.of(draft));
        when(formVersionRepository.save(any(ApplicationFormVersion.class))).thenReturn(submitted);

        var response = service.submit(7L, 10L, request(), "submit-1");

        assertEquals("INC-10", response.incidentNumber());
        assertEquals(List.of(20L), response.applicationIds());
        assertEquals(null, response.analysisJobId(),
                "CUS-17 must not create a single AI job before the batch contract is agreed.");
        verify(application).submit(any(), org.mockito.ArgumentMatchers.eq("submit-1"), any());
        verify(incident).submit(any());
        verify(formVersionRepository).save(argThat(form -> {
            assertEquals("{\"victimAccountTransfers\":[{}],\"fraudAccountDeposits\":[{}],\"refundAssetAccount\":{},\"applicationReason\":\"피해 발생\",\"refundAccountNumber\":\"1234567890\",\"recipientFinancialCompany\":\"우리은행\",\"receiptNumber\":\"INC-10\",\"receiptDate\":\"2026-01-01\",\"applicationDate\":\"2026-01-01\"}", form.getFormData());
            return true;
        }));
    }

    @Test
    void rejectsSubmissionWhenRequiredApplicationFieldIsMissing() {
        ApplicationFormVersion draft = mock(ApplicationFormVersion.class);
        when(draft.getFormData()).thenReturn("{\"victimAccountTransfers\":[]}");
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(20L))
                .thenReturn(Optional.of(draft));

        assertThrows(IllegalArgumentException.class,
                () -> service.submit(7L, 10L, request(), "submit-1"));
    }

    @Test
    void rejectsApplicationThatIsNotDraft() {
        when(application.getStatus()).thenReturn("REVIEW");

        assertThrows(IllegalArgumentException.class,
                () -> service.submit(7L, 10L, request(), "submit-1"));
    }

    @Test
    void submitsWithRequiredAttachmentsAndNoSavedForm() {
        var consents = mock(ApplicationConsentRepository.class);
        var config = new CustomerApplicationProperties();
        config.setSchemaVersion("test-schema");
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, config);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(application.getApplicationType()).thenReturn("COMPENSATION");
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.PRIVACY)).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.EXTERNAL_AI)).thenReturn(true);
        attachRequiredDocuments();
        when(formVersionRepository.save(any(ApplicationFormVersion.class))).thenAnswer(call -> call.getArgument(0));

        var request = new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-07-v2", true), 3L);
        var response = modernService.submit(7L, 10L, request, "submit-1");

        assertEquals("INC-10", response.incidentNumber());
        assertEquals(List.of(20L), response.applicationIds());
        verify(formVersionRepository).save(argThat(form -> form.getVersionNo() == 1
                && "SUBMITTED".equals(form.getVersionType()) && "test-schema".equals(form.getSchemaVersion())));
        verify(incident).submit(any());
        verify(incidentRepository).clearSavedCustomerDraft(7L);
    }

    @Test
    void replayingSubmissionKeepsAnyLaterSavedDraft() {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties());
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllBySubmitKey("submit-1")).thenReturn(List.of(application));
        when(application.getSubmitRequestHash()).thenReturn("20");

        var response = modernService.submit(7L, 10L, request(), "submit-1");

        assertEquals(List.of(20L), response.applicationIds());
        verify(incidentRepository, never()).clearSavedCustomerDraft(7L);
        verifyNoInteractions(formVersionRepository);
    }

    @Test
    void returnsMissingDocumentWhenOnlyAGeneratedReliefPdfIsAttached() {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties());
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.PRIVACY)).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.EXTERNAL_AI)).thenReturn(true);
        var attachments = List.of(
                attached(DocumentType.RELIEF_APPLICATION, "피해구제신청서-0123456789abcdef.pdf"),
                attached(DocumentType.INCIDENT_CONFIRMATION, "경찰 확인원.pdf"),
                attached(DocumentType.ID_CARD, "신분증.jpg"));
        when(evidenceFileRepository.findLatestAttachedDocuments(10L, REQUIRED_TYPES)).thenReturn(attachments);
        var request = new SubmitIncidentRequest(List.of(20L),
                new SubmitIncidentRequest.SubmissionConsent("2026-12-07-v2", true), 3L);

        var exception = assertThrows(InvalidApplicationDocumentsException.class,
                () -> modernService.submit(7L, 10L, request, "submit-1"));

        assertEquals(List.of(new InvalidApplicationDocumentsException.Issue(
                DocumentType.RELIEF_APPLICATION, null, null, "MISSING_DOCUMENT", "필수 서류를 첨부해 주세요.")), exception.issues());
        verify(incidentRepository, never()).clearSavedCustomerDraft(7L);
        verifyNoInteractions(formVersionRepository);
    }

    @Test
    void stillRequiresAnExplicitSubmissionAgreement() {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties());
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        var request = new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-07-v2", false), 3L);

        assertThrows(IllegalArgumentException.class, () -> modernService.submit(7L, 10L, request, "submit-1"));
        verifyNoInteractions(formVersionRepository);
        verify(application, never()).submit(any(), any(), any());
    }

    @Test
    void submitsBothApplicationsWithASavedFormAndNoQuestionnaire() {
        var consents = mock(ApplicationConsentRepository.class);
        var config = new CustomerApplicationProperties();
        config.setSchemaVersion("test-schema");
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, config);

        var compensation = mock(Application.class);
        when(compensation.getId()).thenReturn(21L);
        when(compensation.getApplicationType()).thenReturn("COMPENSATION");
        when(compensation.getStatus()).thenReturn("DRAFT");
        when(application.getApplicationType()).thenReturn("REFUND");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(application, compensation));
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.PRIVACY)).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.EXTERNAL_AI)).thenReturn(true);
        attachRequiredDocuments();
        var form = mock(ApplicationFormVersion.class);
        when(form.getVersionNo()).thenReturn(1);
        when(form.getSchemaVersion()).thenReturn(config.getSchemaVersion());
        when(form.getFormData()).thenReturn("""
                {"customerDraft":{"evidenceIntake":true},"transactionSelectionMode":"LEDGER",
                 "victimAccountTransfers":[{"amount":50000}],"fraudAccountDeposits":[{"amount":50000}],
                 "compensationForm":{"evidenceTransfers":[{"amount":50000}]}}
                """);
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(20L)).thenReturn(Optional.of(form));
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(21L)).thenReturn(Optional.of(form));
        when(formVersionRepository.save(any(ApplicationFormVersion.class))).thenAnswer(call -> call.getArgument(0));

        var policy = CustomerConsentPolicy.FORMS.stream()
                .filter(item -> CustomerConsentPolicy.SUBMISSION.equals(item.consentType())).findFirst().orElseThrow();
        var request = new SubmitIncidentRequest(List.of(20L, 21L),
                new SubmitIncidentRequest.SubmissionConsent(policy.consentVersion(), true), 3L);
        var response = modernService.submit(7L, 10L, request, "submit-1");

        assertEquals("INC-10", response.incidentNumber());
        assertEquals(List.of(20L, 21L), response.applicationIds());
        verify(compensation).submit(any(), org.mockito.ArgumentMatchers.eq("submit-1"), any());
        verify(incident).submit(any());
        verify(consents, times(2)).save(argThat(consent ->
                policy.consentVersion().equals(consent.getPolicyVersion()) && policy.content().equals(consent.getPolicyText())));
    }

    private void attachRequiredDocuments() {
        var attachments = List.of(
                attached(DocumentType.RELIEF_APPLICATION, "신청서 원본.pdf"),
                attached(DocumentType.INCIDENT_CONFIRMATION, "경찰 확인원.pdf"),
                attached(DocumentType.ID_CARD, "신분증.jpg"));
        when(evidenceFileRepository.findLatestAttachedDocuments(10L, REQUIRED_TYPES)).thenReturn(attachments);
    }

    private EvidenceFileRepository.AttachedDocument attached(DocumentType type, String filename) {
        var document = mock(EvidenceFileRepository.AttachedDocument.class);
        when(document.getDocumentType()).thenReturn(type.name());
        when(document.getOriginalName()).thenReturn(filename);
        return document;
    }

    private SubmitIncidentRequest request() {
        return new SubmitIncidentRequest(List.of(20L), 3L);
    }
}
