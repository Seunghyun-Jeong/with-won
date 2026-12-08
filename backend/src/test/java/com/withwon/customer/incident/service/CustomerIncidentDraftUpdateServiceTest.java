package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.UpdateIncidentDraftRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerIncidentDraftUpdateServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private CustomerIncidentDraftUpdateService updateService;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        updateService = new CustomerIncidentDraftUpdateService(
                incidentRepository,
                applicationRepository,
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

    @Test
    void keepsBothRefundTransactionsButMarksOnlyTheEvidenceMatchForCompensation() {
        var incident = draftIncident(2L);
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(
                new Application(incident, "REFUND", "DRAFT"), new Application(incident, "COMPENSATION", "DRAFT")));

        var transactionRepository = mock(TransactionRepository.class);
        var associations = mock(IncidentTransactionRepository.class);
        var directTransfer = draftTransaction(incident, 20L);
        var unauthorizedTransfer = draftTransaction(incident, 21L);
        when(associations.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(directTransfer, unauthorizedTransfer));
        var directLedger = mock(OutgoingTransactionProjection.class);
        when(directLedger.getTransactionId()).thenReturn(20L);
        var unauthorizedLedger = mock(OutgoingTransactionProjection.class);
        when(unauthorizedLedger.getTransactionId()).thenReturn(21L);
        when(unauthorizedLedger.getAmount()).thenReturn(BigDecimal.valueOf(9_500_000));
        when(unauthorizedLedger.getOccurredAt()).thenReturn(LocalDateTime.parse("2026-11-18T15:10:42"));
        when(transactionRepository.findByIdsAndCustomer(List.of(20L, 21L), 7L)).thenReturn(List.of(directLedger, unauthorizedLedger));

        var service = new CustomerIncidentDraftUpdateService(incidentRepository, applicationRepository,
                mock(ApplicationFormVersionRepository.class), associations, transactionRepository, new ObjectMapper(),
                mock(CustomerRefundAccountHistory.class));
        var compensation = new UpdateIncidentDraftRequest.CompensationForm("", "", "", "v1", null, Map.of(),
                List.of(new Transfer("2026-11-18T15:10", "은행", "111-222", "", 9_500_000)));
        var request = new UpdateIncidentDraftRequest(null, null, null, "LEDGER", List.of(20L, 21L),
                List.of(21L), compensation, null, null, 2L);

        service.update(7L, 11L, request);

        assertTrue(directTransfer.isRefundTarget());
        assertTrue(unauthorizedTransfer.isRefundTarget());
        assertFalse(directTransfer.isCompensationTarget());
        assertTrue(unauthorizedTransfer.isCompensationTarget());
    }

    private IncidentTransaction draftTransaction(Incident incident, long id) {
        var transaction = mock(BankTransaction.class);
        when(transaction.getId()).thenReturn(id);
        return new IncidentTransaction(incident, transaction, true, true, "PENDING");
    }

    @ParameterizedTest
    @CsvSource({"true, 1", "false, 0"})
    void onlyTemporarySaveReplacesTheResumableDraft(boolean keepAsSavedDraft, int replacements) {
        var forms = mock(ApplicationFormVersionRepository.class);
        var service = new CustomerIncidentDraftUpdateService(incidentRepository, applicationRepository, forms,
                mock(IncidentTransactionRepository.class), mock(TransactionRepository.class), new ObjectMapper(), mock(CustomerRefundAccountHistory.class));
        var incident = draftIncident(3L);
        var customer = mock(Customer.class);
        when(incident.getCustomer()).thenReturn(customer);
        when(customer.getName()).thenReturn("신청인");
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        var application = mock(Application.class);
        when(application.getId()).thenReturn(20L);
        when(application.getStatus()).thenReturn("DRAFT");
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(11L)).thenReturn(List.of(application));

        service.update(7L, 11L, new UpdateIncidentDraftRequest(
                null, null, null, null, null, null, null, Map.of("step", 6), null, keepAsSavedDraft, 3L));

        verify(forms).save(any());
        verify(incidentRepository, times(replacements)).replaceSavedCustomerDraft(7L, 11L);
    }

    private Incident draftIncident(Long version) {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incident.getVersion()).thenReturn(version);
        when(incident.getId()).thenReturn(11L);
        return incident;
    }
}
