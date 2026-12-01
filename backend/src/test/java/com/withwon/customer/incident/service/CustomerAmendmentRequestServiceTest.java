package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.ApplicationRepository;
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
    void rejectsMultipleApplicationIdsUntilRelationSchemaIsAvailable() throws Exception {
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "CORRECT", List.of(1L, 2L), "reason", new ObjectMapper().readTree("{}"), List.of(), 1L);

        assertThrows(IllegalArgumentException.class,
                () -> service.request(7L, 10L, request, "key-multiple"));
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
        when(applicationRepository.findByIdAndIncident_Id(1L, 10L))
                .thenReturn(Optional.of(mock(com.withwon.domain.application.Application.class)));
        when(amendmentRequestRepository.save(any(AmendmentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "ADD_TRANSACTION", List.of(1L), "new transfer", new ObjectMapper().readTree("{}"), List.of(), 1L);

        service.request(7L, 10L, request, "key-3");

        verify(amendmentRequestRepository).save(any(AmendmentRequest.class));
    }
}
