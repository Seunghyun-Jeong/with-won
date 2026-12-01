package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerAmendmentRequestServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private AmendmentRequestRepository amendmentRequestRepository;
    private EvidenceVersionRepository evidenceVersionRepository;
    private CustomerAmendmentRequestService service;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        amendmentRequestRepository = mock(AmendmentRequestRepository.class);
        evidenceVersionRepository = mock(EvidenceVersionRepository.class);
        service = new CustomerAmendmentRequestService(
                incidentRepository, applicationRepository, amendmentRequestRepository,
                evidenceVersionRepository, new ObjectMapper());
    }

    @Test
    void rejectsUnsupportedAmendmentType() throws Exception {
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "UNKNOWN", List.of(1L), "reason", new ObjectMapper().readTree("{}"), List.of(), 1L);

        assertThrows(IllegalArgumentException.class,
                () -> service.request(7L, 10L, request, "key-1"));
    }

    @Test
    void acceptsMultipleApplicationIdsAndPersistsAllRelations() throws Exception {
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "CORRECT", List.of(1L, 2L), "reason", new ObjectMapper().readTree("{}"), List.of(), 1L);

        Incident incident = mock(Incident.class);
        Application first = mock(Application.class);
        Application second = mock(Application.class);
        when(amendmentRequestRepository.findByRequestKey("key-multiple")).thenReturn(Optional.empty());
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(1L);
        when(first.getId()).thenReturn(1L);
        when(second.getId()).thenReturn(2L);
        when(applicationRepository.findAllByIdInAndIncident_Id(List.of(1L, 2L), 10L))
                .thenReturn(List.of(first, second));
        when(amendmentRequestRepository.save(any(AmendmentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AmendmentRequest saved = service.request(7L, 10L, request, "key-multiple");

        verify(amendmentRequestRepository).save(any(AmendmentRequest.class));
        org.junit.jupiter.api.Assertions.assertEquals(List.of(first, second), saved.getApplications());
    }

    @Test
    void rejectsStaleIncidentVersion() throws Exception {
        Incident incident = mock(Incident.class);
        when(amendmentRequestRepository.findByRequestKey("key-2")).thenReturn(Optional.empty());
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(2L);
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "CORRECT", List.of(1L), "reason", new ObjectMapper().readTree("{}"), List.of(), 1L);

        assertThrows(IncidentVersionConflictException.class,
                () -> service.request(7L, 10L, request, "key-2"));
    }

    @Test
    void persistsRequestedCustomerOwnedAmendment() throws Exception {
        Incident incident = mock(Incident.class);
        when(amendmentRequestRepository.findByRequestKey("key-3")).thenReturn(Optional.empty());
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(1L);
        Application application = mock(Application.class);
        when(application.getId()).thenReturn(1L);
        when(applicationRepository.findAllByIdInAndIncident_Id(List.of(1L), 10L))
                .thenReturn(List.of(application));
        when(amendmentRequestRepository.save(any(AmendmentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "ADD_TRANSACTION", List.of(1L), "new transfer", new ObjectMapper().readTree("{}"), List.of(), 1L);

        service.request(7L, 10L, request, "key-3");

        verify(amendmentRequestRepository).save(any(AmendmentRequest.class));
    }
}
