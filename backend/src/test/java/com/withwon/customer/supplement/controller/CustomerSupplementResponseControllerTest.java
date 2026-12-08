package com.withwon.customer.supplement.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.incident.controller.SupplementResponseRequest;
import com.withwon.customer.incident.service.CustomerSupplementResponseService;
import com.withwon.domain.supplement.SupplementResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerSupplementResponseControllerTest {

    private CustomerSupplementResponseService service;
    private CustomerSupplementResponseController controller;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        service = mock(CustomerSupplementResponseService.class);
        controller = new CustomerSupplementResponseController(service);
        authentication = mock(Authentication.class);
        when(authentication.getPrincipal())
                .thenReturn(new AuthSessionService.SessionPrincipal(7L, "CUSTOMER"));
    }

    @Test
    void passesAuthenticatedCustomerToSpecificationPath() {
        SupplementResponse response = mock(SupplementResponse.class);
        when(response.getId()).thenReturn(101L);
        when(response.getSupplementRequestId()).thenReturn(55L);
        when(response.getSubmittedAt()).thenReturn(java.time.LocalDateTime.now());
        var submission = new CustomerSupplementResponseService.SubmissionResult(
                response, java.util.List.of(201L), 3L);
        when(service.submitWithResult(eq(7L), eq(55L), eq(new SupplementResponseRequest(
                null, "message", null, 3L)), eq("key-1"))).thenReturn(submission);

        var result = controller.submit(authentication, 55L, "key-1",
                new SupplementResponseRequest(null, "message", null, 3L));

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        verify(service).submitWithResult(7L, 55L,
                new SupplementResponseRequest(null, "message", null, 3L), "key-1");
    }
}
