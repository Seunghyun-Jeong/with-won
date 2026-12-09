package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.CustomerProgressStreamController;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.auth.AuthSessionService;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CustomerProgressStreamServiceTest {
    private final IncidentRepository incidents = mock(IncidentRepository.class);
    private final CustomerProgressStreamService service = new CustomerProgressStreamService(incidents);

    @Test
    void sendsChangedWhenFingerprintChanges() throws Exception {
        var before = List.of(row(5L, 1, 3, 2));
        var after = List.of(row(5L, 1, 4, 2));
        when(incidents.findProgressVersions(any())).thenReturn(before, after);
        var emitter = mock(SseEmitter.class);
        service.subscribe(5L, emitter);

        service.checkChanges();

        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void sendsNothingWhenFingerprintIsSame() throws Exception {
        var same = List.of(row(5L, 1, 3, 2));
        when(incidents.findProgressVersions(any())).thenReturn(same);
        var emitter = mock(SseEmitter.class);
        service.subscribe(5L, emitter);

        service.checkChanges();

        verify(emitter, never()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void doesNotQueryWithoutConnections() {
        service.checkChanges();
        service.heartbeat();

        verifyNoInteractions(incidents);
    }

    @Test
    void dropsEmitterWhenHeartbeatFails() throws Exception {
        var same = List.of(row(5L, 1, 3, 2));
        when(incidents.findProgressVersions(any())).thenReturn(same);
        var broken = mock(SseEmitter.class);
        doThrow(new IOException("끊김")).when(broken).send(any(SseEmitter.SseEventBuilder.class));
        service.subscribe(5L, broken);

        service.heartbeat();
        service.heartbeat();

        verify(broken, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void returnsNotFoundForAnotherCustomersIncident() {
        var controller = new CustomerProgressStreamController(incidents, service);
        var authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(new AuthSessionService.SessionPrincipal(7L, "CUSTOMER"));
        when(incidents.findByIdAndCustomer_Id(5L, 7L)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class, () -> controller.progressStream(authentication, 5L));
        verify(incidents, never()).findProgressVersions(any());
    }

    private IncidentRepository.ProgressVersions row(Long id, long version, long applicationVersionSum, long applicationCount) {
        var row = mock(IncidentRepository.ProgressVersions.class);
        when(row.getIncidentId()).thenReturn(id);
        when(row.getIncidentVersion()).thenReturn(version);
        when(row.getApplicationVersionSum()).thenReturn(applicationVersionSum);
        when(row.getApplicationCount()).thenReturn(applicationCount);
        return row;
    }
}
