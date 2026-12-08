package com.withwon.domain.incident;

import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.refund.RefundCompletionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerIncidentServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private ApplicationConsentRepository applicationConsentRepository;
    private SupplementRequestRepository supplementRequestRepository;
    private AmendmentRequestRepository amendmentRequestRepository;
    private RefundResultRecordRepository refundResultRecordRepository;
    private IncidentTransactionRepository incidentTransactionRepository;
    private ApplicationFormVersionRepository applicationFormVersionRepository;
    private CustomerIncidentService customerIncidentService;
    private RefundCompletionService refundCompletionService;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        applicationConsentRepository = mock(ApplicationConsentRepository.class);
        supplementRequestRepository = mock(SupplementRequestRepository.class);
        amendmentRequestRepository = mock(AmendmentRequestRepository.class);
        refundResultRecordRepository = mock(RefundResultRecordRepository.class);
        incidentTransactionRepository = mock(IncidentTransactionRepository.class);
        applicationFormVersionRepository = mock(ApplicationFormVersionRepository.class);
        refundCompletionService = mock(RefundCompletionService.class);
        customerIncidentService = new CustomerIncidentService(
                incidentRepository, applicationRepository, applicationConsentRepository,
                supplementRequestRepository, amendmentRequestRepository, refundResultRecordRepository,
                incidentTransactionRepository, applicationFormVersionRepository, refundCompletionService);
    }

    @Test
    void customerStatusKeepsRefundConfirmationSeparateFromPayment() {
        var incident = mock(Incident.class);
        when(incident.getId()).thenReturn(12L);
        var refund = new Application(incident, "REFUND", "FSS_SUBMITTED");
        var compensation = new Application(incident, "COMPENSATION", "PAYOUT_PENDING");
        when(applicationRepository.findAllByIncident_Customer_IdAndIncident_IdInOrderByIdAsc(7L, List.of(12L)))
                .thenReturn(List.of(refund, compensation));

        assertEquals(Map.of("REFUND", "FSS_SUBMITTED", "COMPENSATION", "PAYOUT_PENDING"),
                customerIncidentService.findCustomerApplicationStatuses(7L, List.of(12L)).get(12L));
        when(refundCompletionService.isCompleted(12L)).thenReturn(true);
        assertEquals(Map.of("REFUND", "REFUND_CONFIRMED", "COMPENSATION", "PAYOUT_PENDING"),
                customerIncidentService.customerApplicationStatuses(12L, List.of(refund, compensation)));
        assertEquals(Map.of("REFUND", "REFUNDED"), customerIncidentService.customerApplicationStatuses(12L,
                List.of(new Application(incident, "REFUND", "REFUNDED"))));
    }

    @Test
    void findsOnlyIncidentsOwnedByCustomer() {
        List<Incident> incidents = List.of(mock(Incident.class));
        when(incidentRepository.findAllByCustomer_IdOrderByCreatedAtDescIdDesc(7L)).thenReturn(incidents);

        assertEquals(incidents, customerIncidentService.findCustomerIncidents(7L));
        verify(incidentRepository).findAllByCustomer_IdOrderByCreatedAtDescIdDesc(7L);
    }

    @Test
    void findsIncidentOnlyWhenItBelongsToCustomer() {
        Incident incident = mock(Incident.class);
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));

        assertEquals(Optional.of(incident), customerIncidentService.findCustomerIncident(7L, 12L));
        verify(incidentRepository).findByIdAndCustomer_Id(12L, 7L);
    }

    @Test
    void rejectsMissingCustomerId() {
        assertThrows(IllegalArgumentException.class,
                () -> customerIncidentService.findCustomerIncidents(null));
    }

    @Test
    void findsApplicationsOnlyForCustomerOwnedIncident() {
        Incident incident = mock(Incident.class);
        List<com.withwon.domain.application.Application> applications = List.of(
                mock(com.withwon.domain.application.Application.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));
        when(applicationRepository.findAllByIncident_IdOrderByIdAsc(12L)).thenReturn(applications);

        assertEquals(applications, customerIncidentService.findCustomerApplications(7L, 12L));
        verify(applicationRepository).findAllByIncident_IdOrderByIdAsc(12L);
    }

    @Test
    void findsConsentsOnlyForCustomerOwnedIncident() {
        Incident incident = mock(Incident.class);
        List<com.withwon.domain.application.ApplicationConsent> consents = List.of(
                mock(com.withwon.domain.application.ApplicationConsent.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));
        when(applicationConsentRepository.findAllByIncident_IdOrderByAgreedAtDesc(12L))
                .thenReturn(consents);

        assertEquals(consents, customerIncidentService.findCustomerConsents(7L, 12L));
        verify(applicationConsentRepository).findAllByIncident_IdOrderByAgreedAtDesc(12L);
    }

    @Test
    void findsSupplementRequestsOnlyForCustomerOwnedIncident() {
        Incident incident = mock(Incident.class);
        List<com.withwon.domain.supplement.SupplementRequest> requests = List.of(
                mock(com.withwon.domain.supplement.SupplementRequest.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));
        when(supplementRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(12L))
                .thenReturn(requests);

        assertEquals(requests, customerIncidentService.findCustomerSupplementRequests(7L, 12L));
        verify(supplementRequestRepository).findAllByIncident_IdOrderByCreatedAtDesc(12L);
    }

    @Test
    void findsAmendmentRequestsOnlyForCustomerOwnedIncident() {
        Incident incident = mock(Incident.class);
        List<com.withwon.domain.amendment.AmendmentRequest> requests = List.of(
                mock(com.withwon.domain.amendment.AmendmentRequest.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));
        when(amendmentRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(12L))
                .thenReturn(requests);

        assertEquals(requests, customerIncidentService.findCustomerAmendmentRequests(7L, 12L));
        verify(amendmentRequestRepository).findAllByIncident_IdOrderByCreatedAtDesc(12L);
    }

    @Test
    void findsRefundResultsOnlyForCustomerOwnedIncident() {
        Incident incident = mock(Incident.class);
        List<com.withwon.domain.refund.RefundResultRecord> results = List.of(
                mock(com.withwon.domain.refund.RefundResultRecord.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(incident));
        when(refundResultRecordRepository.findAllByIncident_IdOrderByVersionNoDesc(12L))
                .thenReturn(results);

        assertEquals(results, customerIncidentService.findCustomerRefundResults(7L, 12L));
        verify(refundResultRecordRepository).findAllByIncident_IdOrderByVersionNoDesc(12L);
    }

    @Test
    void findsIncidentTransactionsOnlyForCustomerOwnedIncident() {
        List<IncidentTransaction> transactions = List.of(mock(IncidentTransaction.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(mock(Incident.class)));
        when(incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(12L)).thenReturn(transactions);

        assertEquals(transactions,
                customerIncidentService.findCustomerIncidentTransactions(7L, 12L));
        verify(incidentTransactionRepository).findAllByIncident_IdOrderByIdAsc(12L);
    }

    @Test
    void findsApplicationFormVersionsOnlyForCustomerOwnedIncident() {
        List<com.withwon.domain.application.ApplicationFormVersion> versions = List.of(
                mock(com.withwon.domain.application.ApplicationFormVersion.class));
        when(incidentRepository.findByIdAndCustomer_Id(12L, 7L)).thenReturn(Optional.of(mock(Incident.class)));
        when(applicationFormVersionRepository
                .findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(12L))
                .thenReturn(versions);

        assertEquals(versions, customerIncidentService.findCustomerApplicationFormVersions(7L, 12L));
        verify(applicationFormVersionRepository)
                .findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(12L);
    }

    @Test
    void appliesStatusAndPaginationForCustomerIncidentList() {
        PageRequest pageable = PageRequest.of(1, 20);
        when(incidentRepository.findAllByCustomer_IdAndStatusOrderByCreatedAtDescIdDesc(
                7L, "SUBMITTED", pageable))
                .thenReturn(new PageImpl<>(List.of()));

        customerIncidentService.findCustomerIncidents(7L, "SUBMITTED", pageable);

        verify(incidentRepository).findAllByCustomer_IdAndStatusOrderByCreatedAtDescIdDesc(
                7L, "SUBMITTED", pageable);
    }
}
