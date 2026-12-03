package com.withwon.customer.consent.service;

import com.withwon.customer.consent.controller.CreateConsentsRequest;
import com.withwon.customer.consent.controller.CreateConsentsRequest.ConsentItem;
import com.withwon.customer.incident.controller.CustomerRequestInvalidException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerConsentServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationConsentRepository consentRepository;
    private CustomerConsentService service;
    private Incident incident;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        consentRepository = mock(ApplicationConsentRepository.class);
        service = new CustomerConsentService(incidentRepository, consentRepository,
                Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        incident = mock(Incident.class);
        when(incident.getVersion()).thenReturn(5L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(consentRepository.findAllByIncident_IdOrderByAgreedAtDesc(11L)).thenReturn(List.of());
        when(consentRepository.save(any(ApplicationConsent.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void 외부_AI_동의는_서버의_버전과_문구와_시각으로_저장한다() {
        var result = service.agree(7L, 11L, request(item("EXTERNAL_AI", ConsentType.EXTERNAL_AI.getPolicyVersion(), true)));

        ArgumentCaptor<ApplicationConsent> saved = ArgumentCaptor.forClass(ApplicationConsent.class);
        verify(consentRepository).save(saved.capture());
        assertEquals("EXTERNAL_AI", saved.getValue().getConsentType());
        assertEquals(ConsentType.EXTERNAL_AI.getPolicyVersion(), saved.getValue().getPolicyVersion());
        assertEquals(ConsentType.EXTERNAL_AI.getPolicyText(), saved.getValue().getPolicyText());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), saved.getValue().getAgreedAt());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), result.agreedAt());
        assertEquals(List.of(saved.getValue()), result.consents());
        assertEquals(5L, result.incident().getVersion());
    }

    @Test
    void 이미_동의한_사건은_행을_또_만들지_않고_기존_동의_시각을_돌려준다() {
        var existing = new ApplicationConsent(incident, "EXTERNAL_AI", "v1",
                LocalDateTime.of(2026, 11, 1, 9, 0), "문구");
        when(consentRepository.findAllByIncident_IdOrderByAgreedAtDesc(11L)).thenReturn(List.of(existing));

        var result = service.agree(7L, 11L,
                request(item("EXTERNAL_AI", ConsentType.EXTERNAL_AI.getPolicyVersion(), true)));

        verify(consentRepository, never()).save(any());
        assertEquals(LocalDateTime.of(2026, 11, 1, 9, 0), result.agreedAt());
        assertEquals(List.of(existing), result.consents());
    }

    @Test
    void 동의하지_않았거나_버전이_다르면_400이다() {
        String version = ConsentType.EXTERNAL_AI.getPolicyVersion();
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request(item("EXTERNAL_AI", version, false))));
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request(item("EXTERNAL_AI", version, null))));
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request(item("EXTERNAL_AI", "v0-old", true))));
        verify(consentRepository, never()).save(any());
    }

    @Test
    void 외부_AI_말고_다른_종류나_빈_목록이나_같은_종류_두_번은_400이다() {
        String version = ConsentType.EXTERNAL_AI.getPolicyVersion();
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request(item("PRIVACY", version, true))));
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request()));
        assertThrows(CustomerRequestInvalidException.class,
                () -> service.agree(7L, 11L, request(item("EXTERNAL_AI", version, true),
                        item("EXTERNAL_AI", version, true))));
        verify(consentRepository, never()).save(any());
    }

    @Test
    void 본인_사건이_아니면_404다() {
        when(incidentRepository.findByIdAndCustomer_Id(11L, 8L)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class, () -> service.agree(8L, 11L,
                request(item("EXTERNAL_AI", ConsentType.EXTERNAL_AI.getPolicyVersion(), true))));
        verify(consentRepository, never()).save(any());
    }

    private ConsentItem item(String type, String version, Boolean agreed) {
        return new ConsentItem(type, version, agreed);
    }

    private CreateConsentsRequest request(ConsentItem... items) {
        return new CreateConsentsRequest(List.of(items));
    }
}
