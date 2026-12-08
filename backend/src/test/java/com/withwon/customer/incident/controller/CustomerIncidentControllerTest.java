package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.service.CustomerIncidentDraftService;
import com.withwon.customer.incident.service.CustomerIncidentDraftUpdateService;
import com.withwon.customer.incident.service.CustomerSupplementResponseService;
import com.withwon.customer.transaction.service.CustomerTransactionService;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceQueryService;
import com.withwon.domain.application.Application;
import com.withwon.domain.incident.CustomerIncidentService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.transaction.TransactionSearchProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerIncidentControllerTest {

    private CustomerIncidentService incidentService;
    private EvidenceQueryService evidenceQueryService;
    private CustomerIncidentController controller;
    private CustomerTransactionService transactionService;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        incidentService = mock(CustomerIncidentService.class);
        evidenceQueryService = mock(EvidenceQueryService.class);
        transactionService = mock(CustomerTransactionService.class);
        controller = new CustomerIncidentController(
                incidentService,
                evidenceQueryService,
                mock(CustomerIncidentDraftService.class),
                mock(CustomerIncidentDraftUpdateService.class),
                mock(CustomerSupplementResponseService.class),
                transactionService,
                mock(com.withwon.customer.incident.service.CustomerIncidentSubmitService.class));
        authentication = mock(Authentication.class);
        when(authentication.getPrincipal())
                .thenReturn(new AuthSessionService.SessionPrincipal(7L, "CUSTOMER"));
    }

    @Test
    void returnsCustomerIncidentPageWithValidatedParameters() {
        when(incidentService.findCustomerIncidents(7L, "SUBMITTED",
                PageRequest.of(1, 20, org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 20), 21));

        var result = controller.list(authentication, "SUBMITTED", 1, 20);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(1, result.getBody().page());
        assertEquals(20, result.getBody().size());
    }

    @Test
    void includesProcedureStatusesForEachIncidentOnThePage() {
        var incident = mock(Incident.class);
        when(incident.getId()).thenReturn(12L);
        var page = PageRequest.of(0, 20, org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        when(incidentService.findCustomerIncidents(7L, null, page)).thenReturn(new PageImpl<>(List.of(incident), page, 1));
        when(incidentService.findCustomerApplicationStatuses(7L, List.of(12L)))
                .thenReturn(Map.of(12L, Map.of("REFUND", "FSS_SUBMITTED", "COMPENSATION", "PAYOUT_PENDING")));

        var result = controller.list(authentication, null, 0, 20);

        assertEquals(Map.of("REFUND", "FSS_SUBMITTED", "COMPENSATION", "PAYOUT_PENDING"),
                result.getBody().content().getFirst().applicationStatuses());
    }

    @Test
    void rejectsIncidentListPageSizeOverMaximum() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.list(authentication, null, 0, 101));
    }

    @Test
    void returnsAvailableTransactionsForAuthenticatedCustomer() {
        when(transactionService.findAvailableTransactions(
                7L, 10L, null, null, 22L, 1, 20))
                .thenReturn(new PageImpl<TransactionSearchProjection>(
                        List.of(), PageRequest.of(1, 20), 0));

        var result = controller.availableTransactions(
                authentication, 10L, null, null, 22L, 1, 20);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(1, result.getBody().page());
        verify(transactionService).findAvailableTransactions(
                7L, 10L, null, null, 22L, 1, 20);
    }

    @Test
    void rejectsAvailableTransactionsWhenPageIsNegative() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.availableTransactions(authentication, 10L, null, null, null, -1, 20));
    }

    @Test
    void returnsOnlyCustomerOwnedIncidentDetail() {
        Incident incident = mock(Incident.class);
        Customer customer = mock(Customer.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getCustomer()).thenReturn(customer);
        when(incidentService.findCustomerIncident(7L, 10L)).thenReturn(Optional.of(incident));
        when(incidentService.findCustomerApplications(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerConsents(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerSupplementRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerAmendmentRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerRefundResults(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerIncidentTransactions(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerApplicationFormVersions(7L, 10L)).thenReturn(List.of());
        when(evidenceQueryService.findIncidentEvidenceFiles(7L, 10L)).thenReturn(List.of());

        var result = controller.detail(authentication, 10L, null, null, null);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(List.of(), result.getBody().applications());
        assertEquals(List.of(), result.getBody().consents());
        assertEquals(List.of(), result.getBody().supplementRequests());
        assertEquals(List.of(), result.getBody().amendmentRequests());
        assertEquals(List.of(), result.getBody().refundResults());
        assertEquals(List.of(), result.getBody().results());
        assertEquals(List.of(), result.getBody().evidenceFiles());
        assertEquals(5, result.getBody().documentChecklist().size());
        assertEquals(List.of("RELIEF_APPLICATION", "ID_CARD", "INCIDENT_CONFIRMATION",
                        "TRANSFER_HISTORY", "PRIVACY_CONSENT"),
                result.getBody().documentChecklist().stream()
                        .map(item -> item.documentType())
                        .toList());
        org.junit.jupiter.api.Assertions.assertTrue(result.getBody().documentChecklist().stream()
                .allMatch(item -> item.required() && !item.submitted()));
        assertEquals(0, result.getBody().progress().completed());
        assertEquals(5, result.getBody().progress().total());
        assertEquals(0, result.getBody().progress().percent());
        assertEquals(List.of(), result.getBody().incidentTransactions());
        assertEquals(List.of(), result.getBody().applicationFormVersions());
        assertEquals(null, result.getBody().confirmedFormVersionId());
        verify(incidentService).findCustomerIncident(7L, 10L);
        verify(incidentService).findCustomerApplications(7L, 10L);
        verify(incidentService).findCustomerConsents(7L, 10L);
        verify(incidentService).findCustomerSupplementRequests(7L, 10L);
        verify(incidentService).findCustomerAmendmentRequests(7L, 10L);
        verify(incidentService).findCustomerRefundResults(7L, 10L);
        verify(incidentService).findCustomerIncidentTransactions(7L, 10L);
        verify(incidentService).findCustomerApplicationFormVersions(7L, 10L);
        verify(evidenceQueryService).findIncidentEvidenceFiles(7L, 10L);
    }

    @Test
    void includesOnlyRequestedIncidentHistory() {
        Incident incident = mock(Incident.class);
        Customer customer = mock(Customer.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getCustomer()).thenReturn(customer);
        when(incidentService.findCustomerIncident(7L, 10L)).thenReturn(Optional.of(incident));
        when(incidentService.findCustomerApplications(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerConsents(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerRefundResults(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerIncidentTransactions(7L, 10L)).thenReturn(List.of());
        when(evidenceQueryService.findIncidentEvidenceFiles(7L, 10L)).thenReturn(List.of());

        var result = controller.detail(authentication, 10L, java.util.Set.of("VERSIONS"), null, null);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(List.of(), result.getBody().supplementRequests());
        assertEquals(List.of(), result.getBody().amendmentRequests());
        assertEquals(List.of(), result.getBody().applicationFormVersions());
        verify(incidentService).findCustomerApplicationFormVersions(7L, 10L);
        org.mockito.Mockito.verify(incidentService, org.mockito.Mockito.never())
                .findCustomerSupplementRequests(7L, 10L);
        org.mockito.Mockito.verify(incidentService, org.mockito.Mockito.never())
                .findCustomerAmendmentRequests(7L, 10L);
    }

    @Test
    void rejectsUnknownIncidentDetailInclude() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.detail(authentication, 10L, java.util.Set.of("UNKNOWN"), null, null));
    }

    @Test
    void rejectsNonPositiveIncidentDetailSelectionIds() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.detail(authentication, 10L, null, 0L, null));
        assertThrows(IllegalArgumentException.class,
                () -> controller.detail(authentication, 10L, null, null, 0L));
    }

    @Test
    void marksSubmittedCustomerDocumentsInChecklist() {
        Incident incident = mock(Incident.class);
        Customer customer = mock(Customer.class);
        EvidenceFile evidenceFile = mock(EvidenceFile.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getCustomer()).thenReturn(customer);
        when(evidenceFile.getDocumentType()).thenReturn("ID_CARD");
        when(evidenceQueryService.findIncidentEvidenceFiles(7L, 10L))
                .thenReturn(List.of(evidenceFile));
        when(incidentService.findCustomerIncident(7L, 10L)).thenReturn(Optional.of(incident));
        when(incidentService.findCustomerApplications(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerConsents(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerSupplementRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerAmendmentRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerRefundResults(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerIncidentTransactions(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerApplicationFormVersions(7L, 10L)).thenReturn(List.of());

        var result = controller.detail(authentication, 10L, null, null, null);

        var idCard = result.getBody().documentChecklist().stream()
                .filter(item -> "ID_CARD".equals(item.documentType()))
                .findFirst()
                .orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(idCard.submitted());
        assertEquals(1, result.getBody().progress().completed());
        assertEquals(5, result.getBody().progress().total());
        assertEquals(20, result.getBody().progress().percent());
    }

    @Test
    void exposesApplicationStatusAsCustomerResultWithoutFinancialDetails() {
        Incident incident = mock(Incident.class);
        Customer customer = mock(Customer.class);
        Application application = mock(Application.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getCustomer()).thenReturn(customer);
        when(application.getId()).thenReturn(101L);
        when(application.getApplicationType()).thenReturn("RELIEF");
        when(application.getStatus()).thenReturn("PAID");
        when(incidentService.findCustomerIncident(7L, 10L)).thenReturn(Optional.of(incident));
        when(incidentService.findCustomerApplications(7L, 10L)).thenReturn(List.of(application));
        when(incidentService.findCustomerConsents(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerSupplementRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerAmendmentRequests(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerRefundResults(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerIncidentTransactions(7L, 10L)).thenReturn(List.of());
        when(incidentService.findCustomerApplicationFormVersions(7L, 10L)).thenReturn(List.of());
        when(evidenceQueryService.findIncidentEvidenceFiles(7L, 10L)).thenReturn(List.of());

        var result = controller.detail(authentication, 10L, null, null, null);

        assertEquals(1, result.getBody().results().size());
        assertEquals(101L, result.getBody().results().getFirst().applicationId());
        assertEquals("PAID", result.getBody().results().getFirst().status());
    }
}
