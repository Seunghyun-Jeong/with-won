package com.withwon.customer.consent.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.consent.service.CustomerConsentService;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.incident.Incident;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerConsentControllerTest {

    @Test
    void 인증된_고객으로_동의를_저장하고_201과_동의_목록을_돌려준다() {
        var service = mock(CustomerConsentService.class);
        var controller = new CustomerConsentController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal())
                .thenReturn(new AuthSessionService.SessionPrincipal(7L, "CUSTOMER"));
        var request = new CreateConsentsRequest(
                List.of(new CreateConsentsRequest.ConsentItem("EXTERNAL_AI", "v1", true)));
        Incident incident = mock(Incident.class);
        when(incident.getVersion()).thenReturn(5L);
        LocalDateTime agreedAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        var consent = new ApplicationConsent(incident, "EXTERNAL_AI", "v1", agreedAt, "문구");
        when(service.agree(7L, 11L, request))
                .thenReturn(new CustomerConsentService.AgreedConsents(incident, List.of(consent), agreedAt));

        var result = controller.create(authentication, 11L, request);

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        assertEquals(agreedAt, result.getBody().agreedAt());
        assertEquals(5L, result.getBody().version());
        assertEquals("EXTERNAL_AI", result.getBody().consents().get(0).consentType());
        verify(service).agree(7L, 11L, request);
    }
}
