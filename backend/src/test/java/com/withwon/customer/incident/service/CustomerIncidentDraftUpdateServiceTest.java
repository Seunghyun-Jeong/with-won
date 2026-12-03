package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.customer.incident.controller.CompensationFormRequest;
import com.withwon.customer.incident.controller.CompensationFormRequest.AnswerEntry;
import com.withwon.customer.incident.controller.CustomerRequestInvalidException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.ReliefApplicationFormRequest;
import com.withwon.customer.incident.controller.SubmitIncidentRequest;
import com.withwon.customer.incident.controller.UpdateIncidentDraftRequest;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.transaction.controller.TransactionAlreadyConfirmedException;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerIncidentDraftUpdateServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private ApplicationFormVersionRepository formVersionRepository;
    private IncidentTransactionRepository incidentTransactionRepository;
    private TransactionRepository transactionRepository;
    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
    private jakarta.persistence.EntityManager entityManager;
    private CustomerIncidentDraftUpdateService updateService;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        formVersionRepository = mock(ApplicationFormVersionRepository.class);
        incidentTransactionRepository = mock(IncidentTransactionRepository.class);
        transactionRepository = mock(TransactionRepository.class);
        entityManager = mock(jakarta.persistence.EntityManager.class);
        CustomerApplicationProperties properties = new CustomerApplicationProperties();
        properties.setSchemaVersion("v1");
        updateService = new CustomerIncidentDraftUpdateService(
                incidentRepository,
                applicationRepository,
                formVersionRepository,
                incidentTransactionRepository,
                transactionRepository,
                properties,
                objectMapper,
                entityManager,
                Clock.fixed(Instant.parse("2026-11-25T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void updatesDescriptionWithoutReplacingApplicationsWhenFieldIsAbsent() {
        Incident incident = draftIncident(4L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(4L)).thenReturn(List.of());

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, "updated", 4L));

        verify(applicationRepository, never()).deleteAllByIncident_Id(11L);
        verify(applicationRepository).findAllByIncident_IdOrderByIdAsc(11L);
        verify(incident).updateDescription("updated");
    }

    @Test
    void replacesDraftApplicationsWhenApplicationTypesAreProvided() {
        Incident incident = draftIncident(2L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of());
        when(applicationRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        updateService.update(7L, 11L,
                new UpdateIncidentDraftRequest(List.of("COMPENSATION"), null, 2L));

        verify(applicationRepository).deleteAllByIncident_Id(11L);
        verify(applicationRepository).saveAll(any());
    }

    @Test
    void rejectsStaleVersion() {
        Incident incident = draftIncident(3L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        assertThrows(IncidentVersionConflictException.class,
                () -> updateService.update(7L, 11L,
                        new UpdateIncidentDraftRequest(null, "stale", 2L)));
        verify(incident, never()).updateDescription("stale");
    }

    // ---- 피해 거래 고르기 ----

    @Test
    void 거래_필드가_없으면_고른_거래를_그대로_둔다() {
        Incident incident = draftIncident(2L);
        givenIncident(incident);

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, "updated", 2L));

        verify(incidentTransactionRepository, never()).deleteAll(anyCollection());
        verify(incidentTransactionRepository, never()).saveAll(anyCollection());
    }

    @Test
    void 빈_배열이면_고른_거래_행만_모두_지운다() {
        givenIncident(draftIncident(2L));
        IncidentTransaction one = row(1L, "SELECTED");
        IncidentTransaction confirmed = row(2L, "CONFIRMED");
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(one, confirmed));

        updateService.update(7L, 11L, transactionRequest(null, List.of()));

        verify(incidentTransactionRepository).deleteAll(List.of(one));
        verify(incidentTransactionRepository).saveAll(List.of());
    }

    @Test
    void 증빙만_모드는_거래_목록이_없어도_고른_거래를_비운다() {
        givenIncident(draftIncident(2L));
        IncidentTransaction one = row(1L, "SELECTED");
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(one));

        updateService.update(7L, 11L, transactionRequest("EVIDENCE_ONLY", null));

        verify(incidentTransactionRepository).deleteAll(List.of(one));
    }

    @Test
    void 증빙만_모드에_거래가_있으면_400이다() {
        givenIncident(draftIncident(2L));

        assertThrows(CustomerRequestInvalidException.class,
                () -> updateService.update(7L, 11L, transactionRequest("EVIDENCE_ONLY", List.of(1L))));
        verify(incidentTransactionRepository, never()).saveAll(anyCollection());
    }

    @Test
    void 모르는_모드_값은_400이다() {
        givenIncident(draftIncident(2L));

        assertThrows(CustomerRequestInvalidException.class,
                () -> updateService.update(7L, 11L, transactionRequest("ALL", List.of(1L))));
    }

    @Test
    void 목록이_바뀌면_빠진_거래는_지우고_새_거래만_SELECTED로_넣는다() {
        givenIncident(draftIncident(2L));
        IncidentTransaction one = row(1L, "SELECTED");
        IncidentTransaction two = row(2L, "SELECTED");
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(one, two));
        givenOwned(2L, 3L);
        BankTransaction three = bankTransaction(3L);
        when(transactionRepository.getReferenceById(3L)).thenReturn(three);

        updateService.update(7L, 11L, transactionRequest("SELECTED_TRANSACTIONS", List.of(2L, 3L, 3L)));

        verify(incidentTransactionRepository).deleteAll(List.of(one));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<IncidentTransaction>> saved = ArgumentCaptor.forClass(List.class);
        verify(incidentTransactionRepository).saveAll(saved.capture());
        assertEquals(1, saved.getValue().size());
        IncidentTransaction added = saved.getValue().get(0);
        assertEquals(three, added.getTransaction());
        assertEquals("SELECTED", added.getReviewStatus());
        assertTrue(added.isRefundTarget());
        assertTrue(added.isCompensationTarget());
    }

    @Test
    void 확정된_거래와_제외된_거래는_건드리지_않고_새_행도_만들지_않는다() {
        givenIncident(draftIncident(2L));
        IncidentTransaction confirmed = row(5L, "CONFIRMED");
        IncidentTransaction rejected = row(6L, "REJECTED");
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(11L))
                .thenReturn(List.of(confirmed, rejected));
        givenOwned(5L, 6L, 7L);
        BankTransaction seven = bankTransaction(7L);
        when(transactionRepository.getReferenceById(7L)).thenReturn(seven);

        updateService.update(7L, 11L, transactionRequest(null, List.of(5L, 6L, 7L)));

        verify(incidentTransactionRepository).deleteAll(List.of());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<IncidentTransaction>> saved = ArgumentCaptor.forClass(List.class);
        verify(incidentTransactionRepository).saveAll(saved.capture());
        assertEquals(List.of(7L), saved.getValue().stream().map(row -> row.getTransaction().getId()).toList());
    }

    @Test
    void 본인_출금_거래가_아닌_id가_있으면_400이고_저장하지_않는다() {
        givenIncident(draftIncident(2L));
        givenOwned(1L);

        assertThrows(CustomerRequestInvalidException.class,
                () -> updateService.update(7L, 11L, transactionRequest(null, List.of(1L, 99L))));
        verify(incidentTransactionRepository, never()).saveAll(anyCollection());
        verify(incidentTransactionRepository, never()).deleteAll(anyCollection());
    }

    @Test
    void 다른_사건에서_이미_확정된_거래면_409다() {
        givenIncident(draftIncident(2L));
        givenOwned(1L);
        when(incidentTransactionRepository.existsByReservedTransactionIdInAndIncident_IdNot(List.of(1L), 11L))
                .thenReturn(true);

        assertThrows(TransactionAlreadyConfirmedException.class,
                () -> updateService.update(7L, 11L, transactionRequest(null, List.of(1L))));
        verify(incidentTransactionRepository, never()).saveAll(anyCollection());
    }

    @Test
    void 응답의_고른_거래_개수와_금액은_거래_필드가_없는_요청에서도_실제_값이다() {
        givenIncident(draftIncident(2L));
        var selected = List.of(outgoing(new BigDecimal("1000.00")), outgoing(new BigDecimal("2500.00")));
        when(transactionRepository.findSelectedOutgoing(11L)).thenReturn(selected);

        var updated = updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, "updated", 2L));

        assertEquals(2, updated.selectedTransactionCount());
        assertEquals(3500L, updated.totalSelectedAmount());
    }

    // ---- 자율배상 신청서 답 ----

    @Test
    void 자율배상_신청서_답은_맨_위_버전_내용을_둔_채_새_DRAFT_버전으로_저장한다() throws Exception {
        givenIncident(draftIncident(2L));
        Application compensation = application(20L, "COMPENSATION");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(compensation));
        givenTopVersion(20L, 3, "{\"applicationReason\":\"피해\"}", "RELIEF_APP_V1");

        updateService.update(7L, 11L, compensationRequest(validCompensationForm()));

        ApplicationFormVersion saved = savedVersion();
        assertEquals(4, saved.getVersionNo());
        assertEquals("DRAFT", saved.getVersionType());
        assertEquals("RELIEF_APP_V1", saved.getSchemaVersion());
        JsonNode data = objectMapper.readTree(saved.getFormData());
        assertEquals("피해", data.get("applicationReason").asText());
        JsonNode form = data.get("compensationForm");
        assertEquals("v1", form.get("schemaVersion").asText());
        assertEquals("메모", form.get("additionalNotes").asText());
        assertEquals("FT_NO_LOCK", form.get("answers").get(0).get("itemCode").asText());
        assertEquals("NO", form.get("answers").get(0).get("answer").asText());
    }

    @Test
    void 맨_위_버전이_없으면_compensationForm만_담고_스키마_버전은_피해구제_기본값이다() throws Exception {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));

        updateService.update(7L, 11L, compensationRequest(validCompensationForm()));

        ApplicationFormVersion saved = savedVersion();
        assertEquals(1, saved.getVersionNo());
        assertEquals("RELIEF_APP_V1", saved.getSchemaVersion());
        JsonNode data = objectMapper.readTree(saved.getFormData());
        assertEquals(1, data.size());
        assertTrue(data.has("compensationForm"));
    }

    @Test
    void 자율배상_답은_자율배상_신청에만_저장한다() {
        givenIncident(draftIncident(2L));
        Application relief = application(19L, "RELIEF");
        Application compensation = application(20L, "COMPENSATION");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(relief, compensation));

        updateService.update(7L, 11L, compensationRequest(validCompensationForm()));

        verify(formVersionRepository).save(any(ApplicationFormVersion.class));
        assertEquals(20L, savedVersion().getApplication().getId());
    }

    @Test
    void 피해구제_신청서와_같이_오면_버전_하나로_합쳐_저장한다() throws Exception {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, null, reliefForm(), null, null,
                validCompensationForm(), 2L));

        ApplicationFormVersion saved = savedVersion();
        JsonNode data = objectMapper.readTree(saved.getFormData());
        assertEquals("사유", data.get("applicationReason").asText());
        assertEquals("v1", data.get("compensationForm").get("schemaVersion").asText());
    }

    @Test
    void 피해구제_신청서를_다시_저장해도_이전_자율배상_답을_옮겨_담는다() throws Exception {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));
        givenTopVersion(20L, 1, "{\"applicationReason\":\"옛 사유\",\"compensationForm\":"
                + "{\"schemaVersion\":\"v1\",\"answers\":[{\"itemCode\":\"FT_NO_LOCK\",\"answer\":\"NO\"}]}}",
                "RELIEF_APP_V1");

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, null, reliefForm(), 2L));

        JsonNode data = objectMapper.readTree(savedVersion().getFormData());
        assertEquals("사유", data.get("applicationReason").asText());
        assertEquals("NO", data.get("compensationForm").get("answers").get(0).get("answer").asText());
    }

    @Test
    void 저장한_피해구제_필드와_자율배상_답은_제출_검사를_통과한다() {
        givenIncident(draftIncident(2L));
        Application compensation = application(20L, "COMPENSATION");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(compensation));
        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, null, reliefForm(), null, null,
                validCompensationForm(), 2L));
        ApplicationFormVersion saved = savedVersion();

        var evidenceFiles = mock(EvidenceFileRepository.class);
        when(evidenceFiles.existsByIncident_IdAndDocumentType(11L, "PRIVACY_CONSENT")).thenReturn(true);
        var submitVersions = mock(ApplicationFormVersionRepository.class);
        when(submitVersions.findTopByApplication_IdOrderByVersionNoDesc(20L)).thenReturn(Optional.of(saved));
        when(submitVersions.save(any(ApplicationFormVersion.class))).thenAnswer(call -> call.getArgument(0));
        when(compensation.getStatus()).thenReturn("DRAFT");
        var submitService = new CustomerIncidentSubmitService(incidentRepository, applicationRepository,
                submitVersions, evidenceFiles,
                Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        when(applicationRepository.findAllBySubmitKey("key-1")).thenReturn(List.of());

        submitService.submit(7L, 11L, new SubmitIncidentRequest(List.of(20L), 2L), "key-1");

        verify(compensation).submit(any(), any(), any());
    }

    @Test
    void 스키마_버전이_다르면_400이다() {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));
        var form = new CompensationFormRequest(null, null, null, "v0", List.of());

        assertThrows(CustomerRequestInvalidException.class,
                () -> updateService.update(7L, 11L, compensationRequest(form)));
        verify(formVersionRepository, never()).save(any());
    }

    @Test
    void 점검_코드가_아니거나_중복이거나_답_값이_틀리면_400이다() {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));

        assertThrows(CustomerRequestInvalidException.class, () -> updateService.update(7L, 11L,
                compensationRequest(answers(new AnswerEntry("NOT_A_CODE", "YES")))));
        assertThrows(CustomerRequestInvalidException.class, () -> updateService.update(7L, 11L,
                compensationRequest(answers(new AnswerEntry("FT_NO_LOCK", "YES"),
                        new AnswerEntry("FT_NO_LOCK", "NO")))));
        assertThrows(CustomerRequestInvalidException.class, () -> updateService.update(7L, 11L,
                compensationRequest(answers(new AnswerEntry("FT_NO_LOCK", "MAYBE")))));
        assertThrows(CustomerRequestInvalidException.class, () -> updateService.update(7L, 11L,
                compensationRequest(answers(new AnswerEntry("FT_NO_LOCK", null)))));
        verify(formVersionRepository, never()).save(any());
    }

    @Test
    void 자율배상_신청이_없으면_400이다() {
        givenIncident(draftIncident(2L));
        givenApplications(application(19L, "RELIEF"));

        assertThrows(CustomerRequestInvalidException.class,
                () -> updateService.update(7L, 11L, compensationRequest(validCompensationForm())));
        verify(formVersionRepository, never()).save(any());
    }

    @Test
    void 같은_요청에서_신청_종류를_바꾸면_바뀐_뒤_목록으로_자율배상_신청을_확인한다() {
        givenIncident(draftIncident(2L));
        givenApplications(application(19L, "RELIEF"));
        when(applicationRepository.saveAll(any())).thenAnswer(call -> call.getArgument(0));

        assertThrows(CustomerRequestInvalidException.class, () -> updateService.update(7L, 11L,
                new UpdateIncidentDraftRequest(List.of("RELIEF"), null, null, null, null,
                        validCompensationForm(), 2L)));
        verify(applicationRepository, never()).deleteAllByIncident_Id(11L);
    }

    // 사건 version을 올리는 em.lock을 흉내 낸다. 올린 뒤의 version을 incident.getVersion()으로 돌려준다.
    private void givenVersionIncrementedByLock(Incident incident, long before) {
        var version = new java.util.concurrent.atomic.AtomicLong(before);
        when(incident.getVersion()).thenAnswer(call -> version.get());
        org.mockito.Mockito.doAnswer(call -> {
            version.incrementAndGet();
            return null;
        }).when(entityManager).lock(
                org.mockito.ArgumentMatchers.eq(incident), org.mockito.ArgumentMatchers.eq(
                        jakarta.persistence.LockModeType.PESSIMISTIC_FORCE_INCREMENT));
    }

    @Test
    void 고른_거래가_바뀌면_사건_version을_올리고_응답에_올린_값을_낸다() {
        Incident incident = draftIncident(2L);
        givenIncident(incident);
        givenVersionIncrementedByLock(incident, 2L);
        givenOwned(3L);
        BankTransaction three = bankTransaction(3L);
        when(transactionRepository.getReferenceById(3L)).thenReturn(three);

        var updated = updateService.update(7L, 11L, transactionRequest(null, List.of(3L)));

        assertEquals(3L, updated.incident().getVersion());
    }

    @Test
    void 신청서를_저장하면_사건_version을_올린다() {
        Incident incident = draftIncident(2L);
        givenIncident(incident);
        givenVersionIncrementedByLock(incident, 2L);
        givenApplications(application(20L, "COMPENSATION"));

        var updated = updateService.update(7L, 11L, compensationRequest(validCompensationForm()));

        assertEquals(3L, updated.incident().getVersion());
    }

    @Test
    void 바뀐_게_없으면_사건_version을_올리지_않는다() {
        Incident incident = draftIncident(2L);
        givenIncident(incident);
        IncidentTransaction one = row(1L, "SELECTED");
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(one));
        givenOwned(1L);

        updateService.update(7L, 11L, transactionRequest(null, List.of(1L)));

        verify(entityManager, never()).lock(any(), any());
    }

    @Test
    void 설명을_같이_바꾸면_한_번만_올라가도록_flush하고_따로_올리지_않는다() {
        Incident incident = draftIncident(2L);
        givenIncident(incident);
        givenApplications(application(20L, "COMPENSATION"));

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, "설명", null, null, null,
                validCompensationForm(), 2L));

        verify(incidentRepository).flush();
        verify(entityManager, never()).lock(any(), any());
    }

    @Test
    void form_data의_날짜는_ISO_문자열로_저장한다() {
        givenIncident(draftIncident(2L));
        givenApplications(application(20L, "COMPENSATION"));
        var transfer = new ReliefApplicationFormRequest.TransferEntry(null, null, null, null, null,
                LocalDateTime.of(2026, 11, 18, 15, 41), null, null);
        var deposit = new ReliefApplicationFormRequest.FraudAccountDeposit(null, null, null,
                LocalDateTime.of(2026, 11, 18, 15, 42), null, null);
        var relief = new ReliefApplicationFormRequest(null, List.of(transfer), List.of(deposit), null, "사유", "123");
        var compensation = new CompensationFormRequest(LocalDateTime.of(2026, 11, 18, 15, 43), null, null, "v1", List.of());

        updateService.update(7L, 11L, new UpdateIncidentDraftRequest(null, null, relief, null, null, compensation, 2L));

        String formData = savedVersion().getFormData();
        assertTrue(formData.contains("\"transferredAt\":\"2026-11-18T15:41:00\""), formData);
        assertTrue(formData.contains("\"depositedAt\":\"2026-11-18T15:42:00\""), formData);
        assertTrue(formData.contains("\"firstRecognizedAt\":\"2026-11-18T15:43:00\""), formData);
    }

    private void givenApplications(Application... applications) {
        var list = List.of(applications);
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(list);
    }

    private void givenIncident(Incident incident) {
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
    }

    private UpdateIncidentDraftRequest transactionRequest(String mode, List<Long> transactionIds) {
        return new UpdateIncidentDraftRequest(null, null, null, mode, transactionIds, null, 2L);
    }

    private UpdateIncidentDraftRequest compensationRequest(CompensationFormRequest form) {
        return new UpdateIncidentDraftRequest(null, null, null, null, null, form, 2L);
    }

    private CompensationFormRequest validCompensationForm() {
        return new CompensationFormRequest(null, "설명", "메모", "v1",
                List.of(new AnswerEntry("FT_NO_LOCK", "NO"), new AnswerEntry("FT_GAVE_ID", "NA")));
    }

    private CompensationFormRequest answers(AnswerEntry... entries) {
        return new CompensationFormRequest(null, null, null, "v1", List.of(entries));
    }

    private ReliefApplicationFormRequest reliefForm() {
        return new ReliefApplicationFormRequest(null,
                List.of(new ReliefApplicationFormRequest.TransferEntry(null, null, null, null, null, null, null, null)),
                List.of(new ReliefApplicationFormRequest.FraudAccountDeposit(null, null, null, null, null, null)),
                new ReliefApplicationFormRequest.RefundAssetAccount(null, null, null), "사유", "123");
    }

    private Application application(Long id, String type) {
        Application application = mock(Application.class);
        when(application.getId()).thenReturn(id);
        when(application.getApplicationType()).thenReturn(type);
        return application;
    }

    private void givenTopVersion(Long applicationId, int versionNo, String formData, String schemaVersion) {
        ApplicationFormVersion top = mock(ApplicationFormVersion.class);
        when(top.getVersionNo()).thenReturn(versionNo);
        when(top.getFormData()).thenReturn(formData);
        when(top.getSchemaVersion()).thenReturn(schemaVersion);
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(applicationId))
                .thenReturn(Optional.of(top));
    }

    private ApplicationFormVersion savedVersion() {
        ArgumentCaptor<ApplicationFormVersion> saved = ArgumentCaptor.forClass(ApplicationFormVersion.class);
        verify(formVersionRepository).save(saved.capture());
        return saved.getValue();
    }

    private IncidentTransaction row(Long transactionId, String status) {
        return new IncidentTransaction(mock(Incident.class), bankTransaction(transactionId), true, true, status);
    }

    private BankTransaction bankTransaction(Long id) {
        BankTransaction transaction = mock(BankTransaction.class);
        when(transaction.getId()).thenReturn(id);
        return transaction;
    }

    private void givenOwned(Long... ids) {
        var owned = java.util.Arrays.stream(ids).map(id -> outgoing(BigDecimal.ONE)).toList();
        when(transactionRepository.findByIdsAndCustomer(anyCollection(), org.mockito.ArgumentMatchers.eq(7L)))
                .thenReturn(owned);
    }

    private OutgoingTransactionProjection outgoing(BigDecimal amount) {
        OutgoingTransactionProjection projection = mock(OutgoingTransactionProjection.class);
        when(projection.getAmount()).thenReturn(amount);
        return projection;
    }

    private Incident draftIncident(Long version) {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incident.getVersion()).thenReturn(version);
        when(incident.getId()).thenReturn(11L);
        when(incident.getCustomer()).thenReturn(mock(Customer.class));
        return incident;
    }
}
