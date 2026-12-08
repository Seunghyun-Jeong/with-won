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
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    private UploadPrecheckQueryService precheck;
    private CustomerIncidentSubmitService service;
    private Incident incident;
    private Application application;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        formVersionRepository = mock(ApplicationFormVersionRepository.class);
        evidenceFileRepository = mock(EvidenceFileRepository.class);
        precheck = mock(UploadPrecheckQueryService.class);
        when(precheck.read(7L, 10L)).thenReturn(new UploadPrecheckReport(true, true, List.of()));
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
                formVersionRepository, evidenceFileRepository, consents, config, precheck);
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
    void 처음_제출하면_다음_사건번호를_매기고_응답과_제출_폼에_쓴다() {
        var modernService = modernServiceFor(draftIncident());
        when(incidentRepository.nextIncidentNumber()).thenReturn("INC-PC27");

        var response = modernService.submit(7L, 10L, firstSubmissionRequest(), "submit-1");

        assertEquals("INC-PC27", response.incidentNumber());
        verify(formVersionRepository).save(argThat(form -> form.getFormData().contains("\"receiptNumber\":\"INC-PC27\"")));
    }

    @Test
    void 이미_접수된_사건을_다시_제출해도_사건번호를_새로_매기지_않는다() {
        var received = draftIncident();
        received.assignNumber("INC-PC05");
        received.submit(java.time.LocalDateTime.parse("2025-12-31T00:00:00"));
        var modernService = modernServiceFor(received);

        var response = modernService.submit(7L, 10L, firstSubmissionRequest(), "submit-1");

        assertEquals("INC-PC05", response.incidentNumber());
        verify(incidentRepository, never()).nextIncidentNumber();
    }

    @Test
    void 초안은_번호를_가져가지_않아_나중에_제출한_사건이_최댓값_다음_번호를_받는다() {
        var draftA = draftIncident();
        var draftB = draftIncident();
        var modernService = modernServiceFor(draftB);
        when(incidentRepository.nextIncidentNumber()).thenCallRealMethod();
        when(incidentRepository.lockIncidentNumberSequence()).thenReturn(1L);
        when(incidentRepository.findMaxPcNumber()).thenReturn(26L);

        modernService.submit(7L, 10L, firstSubmissionRequest(), "submit-1");

        assertNull(draftA.getIncidentNumber());
        assertEquals("INC-PC27", draftB.getIncidentNumber());
    }

    private Incident draftIncident() {
        var draft = new Incident(null, "DRAFT", null);
        ReflectionTestUtils.setField(draft, "version", 3L);
        return draft;
    }

    private CustomerIncidentSubmitService modernServiceFor(Incident target) {
        var consents = mock(ApplicationConsentRepository.class);
        var config = new CustomerApplicationProperties();
        config.setSchemaVersion("test-schema");
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, config, precheck);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(target));
        when(application.getApplicationType()).thenReturn("COMPENSATION");
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.PRIVACY)).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.EXTERNAL_AI)).thenReturn(true);
        attachRequiredDocuments();
        when(formVersionRepository.save(any(ApplicationFormVersion.class))).thenAnswer(call -> call.getArgument(0));
        return modernService;
    }

    private SubmitIncidentRequest firstSubmissionRequest() {
        return new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-07-v2", true), 3L);
    }

    @Test
    void replayingSubmissionKeepsAnyLaterSavedDraft() {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties(), precheck);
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
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties(), precheck);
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
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties(), precheck);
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
                formVersionRepository, evidenceFileRepository, consents, config, precheck);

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

    private static UploadPrecheckReport.Item item(DocumentType type, long fileId, PrecheckStatus status, boolean confirmed,
                                                 List<PrecheckMessage> reasons) {
        var confirmation = confirmed ? new CustomerConfirmation(java.time.LocalDateTime.of(2026, 12, 7, 10, 0), List.of()) : null;
        return new UploadPrecheckReport.Item(fileId, fileId * 10, type.name(), status, status.canProceed() && confirmed, reasons,
                List.of(), List.of(), confirmation);
    }

    /** 서류 세 종류를 첫 제출 조건(draft, 동의, 첨부)으로 만든 뒤 사전 점검 조회 결과만 바꿔 제출한다. */
    private InvalidApplicationDocumentsException submitWithPrecheck(List<UploadPrecheckReport.Item> items, boolean canProceed) {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties(), precheck);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.isDraft()).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.PRIVACY)).thenReturn(true);
        when(consents.existsByIncident_IdAndConsentType(10L, CustomerConsentPolicy.EXTERNAL_AI)).thenReturn(true);
        attachRequiredDocuments();
        when(precheck.read(7L, 10L)).thenReturn(new UploadPrecheckReport(true, canProceed, items));
        var request = new SubmitIncidentRequest(List.of(20L), new SubmitIncidentRequest.SubmissionConsent("2026-12-07-v2", true), 3L);

        var exception = assertThrows(InvalidApplicationDocumentsException.class,
                () -> modernService.submit(7L, 10L, request, "submit-1"));
        verify(incidentRepository, never()).clearSavedCustomerDraft(7L);
        verifyNoInteractions(formVersionRepository);
        return exception;
    }

    @Test
    void blocksFirstSubmissionWhenADocumentIsNotConfirmed() {
        var exception = submitWithPrecheck(List.of(
                item(DocumentType.RELIEF_APPLICATION, 1, PrecheckStatus.PASSED, true, List.of()),
                item(DocumentType.INCIDENT_CONFIRMATION, 2, PrecheckStatus.UNAVAILABLE, false, List.of()),
                item(DocumentType.ID_CARD, 3, PrecheckStatus.CHECKING, false, List.of())), false);

        assertEquals(List.of(
                new InvalidApplicationDocumentsException.Issue(DocumentType.INCIDENT_CONFIRMATION, 2L, null,
                        "NOT_CONFIRMED", "서류 내용을 확인해 주세요."),
                new InvalidApplicationDocumentsException.Issue(DocumentType.ID_CARD, 3L, null,
                        "NOT_CONFIRMED", "서류 내용을 확인해 주세요.")), exception.issues());
    }

    @Test
    void blocksFirstSubmissionWithThePrecheckReasonOfAWrongOrUnreadableDocument() {
        var exception = submitWithPrecheck(List.of(
                item(DocumentType.RELIEF_APPLICATION, 1, PrecheckStatus.BLOCKED, true,
                        List.of(new PrecheckMessage("WRONG_DOCUMENT", "다른 서류로 보입니다"))),
                item(DocumentType.INCIDENT_CONFIRMATION, 2, PrecheckStatus.BLOCKED, false,
                        List.of(new PrecheckMessage("UNREADABLE", "글자를 읽지 못했어요"))),
                item(DocumentType.ID_CARD, 3, PrecheckStatus.PASSED, true, List.of())), false);

        assertEquals(List.of(
                new InvalidApplicationDocumentsException.Issue(DocumentType.RELIEF_APPLICATION, 1L, null,
                        "WRONG_DOCUMENT", "다른 서류로 보입니다"),
                new InvalidApplicationDocumentsException.Issue(DocumentType.INCIDENT_CONFIRMATION, 2L, null,
                        "UNREADABLE", "글자를 읽지 못했어요")), exception.issues());
    }

    @Test
    void reportsARequiredTypeMissingFromThePrecheckReport() {
        var exception = submitWithPrecheck(List.of(
                item(DocumentType.RELIEF_APPLICATION, 1, PrecheckStatus.PASSED, true, List.of()),
                item(DocumentType.INCIDENT_CONFIRMATION, 2, PrecheckStatus.PASSED, true, List.of())), false);

        assertEquals(List.of(new InvalidApplicationDocumentsException.Issue(
                DocumentType.ID_CARD, null, null, "MISSING_DOCUMENT", "필수 서류를 첨부해 주세요.")), exception.issues());
    }

    @Test
    void submitsWhenEveryDocumentIsConfirmedAndNotOnAReplay() {
        var consents = mock(ApplicationConsentRepository.class);
        var modernService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                formVersionRepository, evidenceFileRepository, consents, new CustomerApplicationProperties(), precheck);
        when(incidentRepository.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllBySubmitKey("submit-1")).thenReturn(List.of(application));
        when(application.getSubmitRequestHash()).thenReturn("20");

        modernService.submit(7L, 10L, request(), "submit-1");

        // 이미 제출된 요청을 다시 보내는 경우는 점검을 보지 않는다
        verifyNoInteractions(precheck);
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
