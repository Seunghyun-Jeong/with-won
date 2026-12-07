package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import com.withwon.customer.evidence.service.InvalidApplicationDocumentsException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.checkitem.CheckItemRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.argThat;

class CustomerIncidentSubmitServiceTest {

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
    void refusesFinalSubmissionWhenAnUploadedDocumentDoesNotPassValidation() {
        var consents = mock(ApplicationConsentRepository.class);
        var documents = mock(CustomerApplicationPreviewService.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, mock(UploadPrecheckQueryService.class),
                mock(CheckItemRepository.class), mock(CustomerApplicationProperties.class), documents);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(application.getApplicationType()).thenReturn("REFUND");
        when(consents.existsByIncident_IdAndConsentType(10L, "PRIVACY")).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, "EXTERNAL_AI")).thenReturn(true);
        for (DocumentType type : CustomerApplicationPreviewService.REQUIRED_DOCUMENTS) {
            when(evidenceFileRepository.existsByIncident_IdAndDocumentType(10L, type.name())).thenReturn(true);
        }
        var form = mock(ApplicationFormVersion.class);
        when(form.getFormData()).thenReturn("""
                {"customerDraft":{"evidenceIntake":true},"victimAccountTransfers":[{}],"fraudAccountDeposits":[{}],
                 "refundAssetAccount":{},"applicationReason":"테스트 경위","refundAccountNumber":"1234567890"}
                """);
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(20L)).thenReturn(Optional.of(form));
        var issue = new InvalidApplicationDocumentsException.Issue(DocumentType.ID_CARD, 31L, "empty.pdf", "EMPTY_DOCUMENT", "빈 문서예요.");
        doThrow(new InvalidApplicationDocumentsException(List.of(issue))).when(documents).requireValidDocuments(7L, 10L);

        var request = new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-03-v1", true), 3L);
        var exception = assertThrows(InvalidApplicationDocumentsException.class,
                () -> modernService.submit(7L, 10L, request, "submit-1"));

        assertEquals(List.of(issue), exception.issues());
        verify(formVersionRepository, never()).save(any());
        verify(application, never()).submit(any(), any(), any());
    }

    @Test
    void acceptsOriginalsWithMissingExtractedFieldsWithoutWaitingForAiPrecheck() {
        var consents = mock(ApplicationConsentRepository.class);
        var documents = mock(CustomerApplicationPreviewService.class);
        var prechecks = mock(UploadPrecheckQueryService.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, prechecks,
                mock(CheckItemRepository.class), mock(CustomerApplicationProperties.class), documents);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(application.getApplicationType()).thenReturn("REFUND");
        when(consents.existsByIncident_IdAndConsentType(10L, "PRIVACY")).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, "EXTERNAL_AI")).thenReturn(true);
        for (DocumentType type : CustomerApplicationPreviewService.REQUIRED_DOCUMENTS) {
            when(evidenceFileRepository.existsByIncident_IdAndDocumentType(10L, type.name())).thenReturn(true);
        }
        var form = mock(ApplicationFormVersion.class);
        when(form.getFormData()).thenReturn("""
                {"customerDraft":{"evidenceIntake":true},"transactionSelectionMode":"LEDGER",
                 "victimAccountTransfers":[{}],"fraudAccountDeposits":[{}],"applicationReason":""}
                """);
        when(form.getVersionNo()).thenReturn(1);
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(20L)).thenReturn(Optional.of(form));
        when(formVersionRepository.save(any(ApplicationFormVersion.class))).thenReturn(mock(ApplicationFormVersion.class));

        var request = new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-03-v1", true), 3L);
        var response = modernService.submit(7L, 10L, request, "submit-1");

        assertEquals(List.of(20L), response.applicationIds());
        verify(documents).requireValidDocuments(7L, 10L);
        verifyNoInteractions(prechecks);
        verify(incident).submit(any());
    }

    private SubmitIncidentRequest request() {
        return new SubmitIncidentRequest(List.of(20L), 3L);
    }
}
