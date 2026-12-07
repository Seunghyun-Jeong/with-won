package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.customer.evidence.controller.UploadConfirmationConflictException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobNotRetryableException;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 고객의 점검 재시도: 어느 작업을 되살릴지와 막는 경우. 큐 규칙(retryFailed)은 AiJobService가 갖고 있어 목으로 둔다.
class UploadPrecheckRetryServiceTest {

    private static final long CUSTOMER = 7L;
    private static final long INCIDENT = 10L;
    private static final long FILE = 55L;
    private static final long VERSION = 101L;

    private IncidentRepository incidents;
    private AiEvidenceRepository evidences;
    private UploadPrecheckQueryService query;
    private AiJobRepository jobs;
    private AiJobService jobService;
    private UploadPrecheckRetryService service;
    private PrecheckStatus status = PrecheckStatus.UNAVAILABLE;
    private final UploadPrecheckReport after = new UploadPrecheckReport(true, false, List.of());
    private int reads;

    @BeforeEach
    void setUp() {
        incidents = mock(IncidentRepository.class);
        evidences = mock(AiEvidenceRepository.class);
        query = mock(UploadPrecheckQueryService.class);
        jobs = mock(AiJobRepository.class);
        jobService = mock(AiJobService.class);
        service = new UploadPrecheckRetryService(new DraftEvidenceFinder(incidents, evidences), query, jobs, jobService);
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidents.findByIdAndCustomer_Id(INCIDENT, CUSTOMER)).thenReturn(Optional.of(incident));
        EvidenceFile file = mock(EvidenceFile.class);
        when(file.getId()).thenReturn(FILE);
        when(file.getDocumentType()).thenReturn("ID_CARD");
        EvidenceVersion version = mock(EvidenceVersion.class);
        when(version.getId()).thenReturn(VERSION);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getSha256()).thenReturn("sha");
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(version));
        when(query.read(CUSTOMER, INCIDENT)).thenAnswer(call -> reads++ == 0
                ? new UploadPrecheckReport(true, false, List.of(new Item(FILE, VERSION, "ID_CARD", status, false, List.of(),
                        List.of(), List.of(), null)))
                : after);
    }

    private AiJob job(long id, JobStatus jobStatus) {
        AiJob job = mock(AiJob.class);
        when(job.getId()).thenReturn(id);
        when(job.getStatus()).thenReturn(jobStatus);
        return job;
    }

    private void givenJobs(AiJob read, AiJob precheck) {
        when(jobs.findByRequestKey(UploadPrecheckQueryService.readKey(versionOf()))).thenReturn(Optional.ofNullable(read));
        when(jobs.findByRequestKey(UploadPrecheckQueryService.precheckKey(versionOf()))).thenReturn(Optional.ofNullable(precheck));
    }

    private EvidenceVersion versionOf() {
        return evidences.findLatestVersions(INCIDENT).getFirst();
    }

    @Test
    void 읽기가_실패한_서류는_읽기_작업을_다시_돌리고_갱신된_조회_결과를_돌려준다() {
        givenJobs(job(1L, JobStatus.FAILED), null);

        assertThat(service.retry(CUSTOMER, INCIDENT, FILE)).isSameAs(after);

        verify(jobService).retryFailed(1L);
    }

    @Test
    void 읽기는_됐고_점검_작업이_실패했으면_점검_작업을_다시_돌린다() {
        givenJobs(job(1L, JobStatus.DONE), job(2L, JobStatus.FAILED));

        service.retry(CUSTOMER, INCIDENT, FILE);

        verify(jobService).retryFailed(2L);
        verify(jobService, never()).retryFailed(1L);
    }

    @Test
    void 점검_불가가_아닌_서류는_재시도를_거절한다() {
        status = PrecheckStatus.PASSED;
        givenJobs(job(1L, JobStatus.FAILED), null);

        assertThatThrownBy(() -> service.retry(CUSTOMER, INCIDENT, FILE))
                .isInstanceOfSatisfying(UploadConfirmationConflictException.class,
                        e -> assertThat(e.code()).isEqualTo("PRECHECK_RETRY_NOT_ALLOWED"));
        verify(jobService, never()).retryFailed(anyLong());
    }

    @Test
    void 되살릴_실패_작업이_없으면_재시도를_거절한다() {
        givenJobs(null, null);

        assertThatThrownBy(() -> service.retry(CUSTOMER, INCIDENT, FILE)).isInstanceOf(UploadConfirmationConflictException.class);
    }

    @Test
    void 큐가_재시도를_거절하면_409로_바꾼다() {
        givenJobs(job(1L, JobStatus.FAILED), null);
        doThrow(new AiJobNotRetryableException("더 최근 작업이 있음")).when(jobService).retryFailed(1L);

        assertThatThrownBy(() -> service.retry(CUSTOMER, INCIDENT, FILE))
                .isInstanceOfSatisfying(UploadConfirmationConflictException.class,
                        e -> assertThat(e.code()).isEqualTo("PRECHECK_RETRY_NOT_ALLOWED"));
    }

    @Test
    void 남의_사건이면_찾지_못한_사건으로_막는다() {
        assertThatThrownBy(() -> service.retry(99L, INCIDENT, FILE)).isInstanceOf(IncidentNotFoundException.class);
        verify(jobService, never()).retryFailed(anyLong());
    }

    @Test
    void 작성_중이_아닌_사건은_막는다() {
        Incident submitted = mock(Incident.class);
        when(submitted.isDraft()).thenReturn(false);
        when(incidents.findByIdAndCustomer_Id(INCIDENT, CUSTOMER)).thenReturn(Optional.of(submitted));

        assertThatThrownBy(() -> service.retry(CUSTOMER, INCIDENT, FILE)).isInstanceOf(DraftUpdateNotAllowedException.class);
    }
}
