package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.SupplementResponseConflictException;
import com.withwon.customer.incident.controller.SupplementResponseRequest;
import com.withwon.customer.incident.controller.ReliefApplicationFormRequest;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.supplement.SupplementResponse;
import com.withwon.domain.supplement.SupplementResponseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerSupplementResponseServiceTest {

    private SupplementRequestRepository requestRepository;
    private SupplementResponseRepository responseRepository;
    private EvidenceVersionRepository evidenceVersionRepository;
    private ApplicationFormVersionRepository formVersionRepository;
    private ApplicationRepository applicationRepository;
    private CustomerSupplementResponseService service;
    private SupplementRequest supplementRequest;

    @BeforeEach
    void setUp() {
        requestRepository = mock(SupplementRequestRepository.class);
        responseRepository = mock(SupplementResponseRepository.class);
        evidenceVersionRepository = mock(EvidenceVersionRepository.class);
        formVersionRepository = mock(ApplicationFormVersionRepository.class);
        applicationRepository = mock(ApplicationRepository.class);
        service = new CustomerSupplementResponseService(
                requestRepository, responseRepository, evidenceVersionRepository,
                formVersionRepository, applicationRepository, new ObjectMapper());
        supplementRequest = mock(SupplementRequest.class);
        when(supplementRequest.getIncidentId()).thenReturn(12L);
        when(supplementRequest.getIncidentVersion()).thenReturn(3L);
    }

    @Test
    void returnsConflictForSameKeyWithDifferentRequest() throws Exception {
    void returnsConflictForSameKeyWithDifferentRequest() {
        SupplementResponse existing = mock(SupplementResponse.class);
        when(existing.getRequestHash()).thenReturn("different-hash");
        when(responseRepository.findByRequestKey("key-1")).thenReturn(Optional.of(existing));
        when(requestRepository.findByIdAndIncident_Customer_Id(55L, 7L))
                .thenReturn(Optional.of(supplementRequest));
        var request = new SupplementResponseRequest(
                List.of(new SupplementResponseRequest.ApplicationUpdate(1L,
                        new ReliefApplicationFormRequest(null, null, null, null, null, null))),
                "message", null, 3L);
                        new ObjectMapper().readTree("{}"))), "message", null, 3L);
        var request = new SupplementResponseRequest(null, "message", null, 3L);

        assertThrows(SupplementResponseConflictException.class,
                () -> service.submitWithResult(7L, 55L, request, "key-1"));
        verify(responseRepository).findByRequestKey("key-1");
    }

    @Test
    void createsNewSubmittedFormVersionAndMarksRequestResponded() {
        when(responseRepository.findByRequestKey("key-success")).thenReturn(Optional.empty());
        when(requestRepository.findByIdAndIncident_Customer_Id(55L, 7L))
                .thenReturn(Optional.of(supplementRequest));

        var application = mock(com.withwon.domain.application.Application.class);
        when(application.getId()).thenReturn(1L);
        when(applicationRepository.findByIdAndIncident_Id(1L, 12L))
                .thenReturn(Optional.of(application));

        var latestVersion = mock(com.withwon.domain.application.ApplicationFormVersion.class);
        when(latestVersion.getVersionNo()).thenReturn(2);
        when(latestVersion.getFormData()).thenReturn("{}");
        when(latestVersion.getSchemaVersion()).thenReturn("v1");
        when(formVersionRepository.findTopByApplication_IdOrderByVersionNoDesc(1L))
                .thenReturn(Optional.of(latestVersion));

        var savedVersion = mock(com.withwon.domain.application.ApplicationFormVersion.class);
        when(savedVersion.getId()).thenReturn(901L);
        when(formVersionRepository.save(any(com.withwon.domain.application.ApplicationFormVersion.class)))
                .thenReturn(savedVersion);

        var savedResponse = mock(SupplementResponse.class);
        when(savedResponse.getId()).thenReturn(902L);
        when(savedResponse.getSupplementRequestId()).thenReturn(55L);
        when(responseRepository.save(any(SupplementResponse.class))).thenReturn(savedResponse);

        var request = new SupplementResponseRequest(
                List.of(new SupplementResponseRequest.ApplicationUpdate(1L,
                        new ReliefApplicationFormRequest(null, null, null, null, null, null))),
                "message", List.of(), 3L);

        var result = service.submitWithResult(7L, 55L, request, "key-success");

        assertEquals(List.of(901L), result.newFormVersionIds());
        verify(supplementRequest).markResponded();
        verify(formVersionRepository).save(any(com.withwon.domain.application.ApplicationFormVersion.class));
        verify(responseRepository).save(any(SupplementResponse.class));
    }

    @Test
    void rejectsEvidenceVersionOwnedByAnotherIncident() throws Exception {
        when(responseRepository.findByRequestKey("key-2")).thenReturn(Optional.empty());
        when(requestRepository.findByIdAndIncident_Customer_Id(55L, 7L))
                .thenReturn(Optional.of(supplementRequest));
        when(evidenceVersionRepository.countByIdInAndEvidenceFile_Incident_IdAndEvidenceFile_Incident_Customer_Id(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(0L);
        var request = new SupplementResponseRequest(
                List.of(new SupplementResponseRequest.ApplicationUpdate(1L,
                        new ReliefApplicationFormRequest(null, null, null, null, null, null))),
                "message", List.of(101L), 3L);

        assertThrows(IllegalArgumentException.class,
                () -> service.submitWithResult(7L, 55L, request, "key-2"));
    }

    @Test
    void rejectsSubmissionWithoutApplicationUpdate() {
        when(responseRepository.findByRequestKey("key-3")).thenReturn(Optional.empty());
        when(requestRepository.findByIdAndIncident_Customer_Id(55L, 7L))
                .thenReturn(Optional.of(supplementRequest));

        var request = new SupplementResponseRequest(List.of(), "message", List.of(), 3L);

        assertThrows(IllegalArgumentException.class,
                () -> service.submitWithResult(7L, 55L, request, "key-3"));
        var request = new SupplementResponseRequest(null, "message", java.util.List.of(101L), 3L);

        assertThrows(IllegalArgumentException.class,
                () -> service.submitWithResult(7L, 55L, request, "key-2"));
    }
}
