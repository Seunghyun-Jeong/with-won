package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerAmendmentRequestServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private AmendmentRequestRepository amendmentRequestRepository;
    private CustomerAmendmentRequestService service;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        amendmentRequestRepository = mock(AmendmentRequestRepository.class);
        service = new CustomerAmendmentRequestService(
                incidentRepository, applicationRepository, amendmentRequestRepository, new ObjectMapper());
    }

    @Test
    void rejectsUnsupportedAmendmentType() throws Exception {
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                1L, null, "UNKNOWN", "reason", new ObjectMapper().readTree("{}"));

        assertThrows(IllegalArgumentException.class,
                () -> service.request(7L, 10L, request, "key-1"));
    }

    @Test
    void rejectsStaleIncidentVersion() throws Exception {
        Incident incident = mock(Incident.class);
        when(amendmentRequestRepository.findByRequestKey("key-2")).thenReturn(Optional.empty());
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(2L);
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                1L, null, "CORRECT", "reason", new ObjectMapper().readTree("{}"));

        assertThrows(IncidentVersionConflictException.class,
                () -> service.request(7L, 10L, request, "key-2"));
    }

    @Test
    void persistsPendingCustomerOwnedAmendment() throws Exception {
        Incident incident = mock(Incident.class);
        when(amendmentRequestRepository.findByRequestKey("key-3")).thenReturn(Optional.empty());
        when(incidentRepository.findByIdAndCustomer_Id(10L, 7L)).thenReturn(Optional.of(incident));
        when(incident.getVersion()).thenReturn(1L);
        when(amendmentRequestRepository.save(any(AmendmentRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                1L, null, "ADD_TRANSACTION", "new transfer", new ObjectMapper().readTree("{}"));

        service.request(7L, 10L, request, "key-3");

        verify(amendmentRequestRepository).save(any(AmendmentRequest.class));
    }
}
