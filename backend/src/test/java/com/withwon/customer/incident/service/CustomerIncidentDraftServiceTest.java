package com.withwon.customer.incident.service;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.customer.incident.controller.DraftDeletionNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerIncidentDraftServiceTest {

    private IncidentRepository incidentRepository;
    private ApplicationRepository applicationRepository;
    private CustomerIncidentDraftService draftService;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        draftService = new CustomerIncidentDraftService(incidentRepository, applicationRepository);
    }

    @Test
    void deletesApplicationsBeforeDraftIncident() {
        Incident incident = mock(Incident.class);
        when(incident.getStatus()).thenReturn("DRAFT");
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        draftService.deleteDraft(7L, 11L);

        verify(applicationRepository).deleteAllByIncident_Id(11L);
        verify(incidentRepository).delete(incident);
    }

    @Test
    void 초안을_지우면_커밋_뒤_원본과_마스킹_사본_파일을_지우고_사본이_없는_서류는_조회에서_뺀다() {
        var jdbc = mock(JdbcTemplate.class);
        var storage = mock(EvidenceStorage.class);
        var service = new CustomerIncidentDraftService(incidentRepository, applicationRepository, jdbc, storage);
        Incident incident = mock(Incident.class);
        when(incident.getStatus()).thenReturn("DRAFT");
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        var sql = ArgumentCaptor.forClass(String.class);
        when(jdbc.queryForList(sql.capture(), eq(String.class), any(Object[].class)))
                .thenReturn(List.of("incidents/11/original", "incidents/11/masked"));

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.deleteDraft(7L, 11L);
            verify(storage, never()).delete(any());
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clear();
        }

        verify(storage).delete("incidents/11/original");
        verify(storage).delete("incidents/11/masked");
        // 사본 키가 null인 서류는 조회에서 빠져 delete가 불리지 않는다.
        assertTrue(sql.getValue().contains("masked_storage_key IS NOT NULL"));
    }

    @Test
    void rejectsSubmittedIncidentDeletion() {
        Incident incident = mock(Incident.class);
        when(incident.getStatus()).thenReturn("SUBMITTED");
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        assertThrows(DraftDeletionNotAllowedException.class,
                () -> draftService.deleteDraft(7L, 11L));
        verify(applicationRepository, never()).deleteAllByIncident_Id(11L);
        verify(incidentRepository, never()).delete(incident);
    }

    @Test
    void rejectsIncidentOwnedByAnotherCustomer() {
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.empty());

        assertThrows(IncidentNotFoundException.class,
                () -> draftService.deleteDraft(7L, 11L));
    }
}
