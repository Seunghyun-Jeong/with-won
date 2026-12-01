package com.withwon.customer.amendment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.controller.CustomerAmendmentRequest;
import com.withwon.customer.incident.service.CustomerAmendmentRequestService;
import com.withwon.domain.amendment.AmendmentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerAmendmentControllerTest {

    private CustomerAmendmentRequestService service;
    private CustomerAmendmentController controller;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        service = mock(CustomerAmendmentRequestService.class);
        controller = new CustomerAmendmentController(service);
        authentication = mock(Authentication.class);
        when(authentication.getPrincipal())
                .thenReturn(new AuthSessionService.SessionPrincipal(7L, "CUSTOMER"));
    }

    @Test
    void passesAuthenticatedCustomerAndIncidentToService() throws Exception {
        CustomerAmendmentRequest request = new CustomerAmendmentRequest(
                "CORRECT", List.of(1L), "reason", new ObjectMapper().readTree("{}"), List.of(), 1L);
        AmendmentRequest amendment = mock(AmendmentRequest.class);
        when(amendment.getStatus()).thenReturn("PENDING");
        when(amendment.getIncidentVersion()).thenReturn(1L);
        when(service.request(7L, 10L, request, "key-1")).thenReturn(amendment);

        var result = controller.request(authentication, 10L, "key-1", request);

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        verify(service).request(7L, 10L, request, "key-1");
    }
}
