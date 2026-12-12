package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.MaskResult;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 서류 읽기(READ)가 마스킹 사본을 저장하고, 사본을 만들지 못해도 읽기는 끝나며, 같은 파일을 복사할 때 사본도 새 키로 복사하는지 확인한다.
class AiJobServiceMaskedCopyTest {

    private static final long INCIDENT = 10L;
    private static final long VERSION = 101L;
    private static final byte[] FILE = {1, 2, 3};
    private static final List<ReadLine> LINES = List.of(new ReadLine(1, new Bbox(0, 0, 1, 1), "900101-1234567"));

    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final AiEvidenceRepository evidences = mock(AiEvidenceRepository.class);
    private final EvidenceVersionRepository versions = mock(EvidenceVersionRepository.class);
    private final EvidenceStorage storage = mock(EvidenceStorage.class);
    private final ReadService reader = mock(ReadService.class);
    private final DocumentMasker documentMasker = mock(DocumentMasker.class);
    private final MaskService masker = mock(MaskService.class);
    private final CaseKnownReader knownReader = mock(CaseKnownReader.class);
    private final MaskLabelStore labelStore = mock(MaskLabelStore.class);
    private final EvidenceVersion version = mock(EvidenceVersion.class);
    private final AiJob job = mock(AiJob.class);
    private AiJobService service;

    @BeforeEach
    void setUp() {
        var tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var incidents = mock(IncidentRepository.class);
        var incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidents.findById(INCIDENT)).thenReturn(Optional.of(incident));
        service = new AiJobService(jobs, evidences, versions, incidents, mock(AiAnalysisVersionRepository.class),
                mock(TimelineEventRepository.class), storage, reader, documentMasker, masker, knownReader, labelStore,
                null, null, null, null, null, null, null, null, null, null, mock(TransactionRepository.class),
                new TransactionTemplate(tm), mock(LlmClient.class), List.of(Duration.ofSeconds(1)));

        when(job.getId()).thenReturn(1L);
        when(job.getIncidentId()).thenReturn(INCIDENT);
        when(job.getJobType()).thenReturn(JobType.READ);
        when(job.getRequestData()).thenReturn("{\"evidenceVersionId\":" + VERSION + "}");
        when(job.getRetryCount()).thenReturn(0);
        when(jobs.findAllByStatusOrderByIdAsc(JobStatus.QUEUED)).thenReturn(List.of(job), List.of());
        when(jobs.claim(eq(1L), any())).thenReturn(1);
        when(jobs.findById(1L)).thenReturn(Optional.of(job));
        var file = mock(EvidenceFile.class);
        when(file.getDocumentType()).thenReturn("ID_CARD");
        when(version.getId()).thenReturn(VERSION);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getSha256()).thenReturn("sha");
        when(version.getStorageKey()).thenReturn("incidents/10/original");
        when(versions.findById(VERSION)).thenReturn(Optional.of(version));
        when(evidences.findFirstByEvidenceFile_Incident_IdAndSha256AndExtractionStatusAndIdNotOrderByIdAsc(
                anyLong(), any(), any(), anyLong())).thenReturn(Optional.empty());
        when(labelStore.labels(INCIDENT)).thenReturn(List.of());
        when(storage.load("incidents/10/original")).thenReturn(new ByteArrayResource(FILE));
        when(reader.read(FILE)).thenReturn(new ReadResult(LINES, "PDF_TEXT", 0));
        when(masker.maskForLlm(any(), any(), any())).thenReturn(new MaskResult(List.of("masked"), List.of()));
    }

    @Test
    void 읽기가_끝나면_마스킹_사본을_저장하고_서류_버전에_키를_단다() {
        when(documentMasker.mask(FILE, LINES)).thenReturn(new DocumentMasker.MaskedCopy(new byte[] {9}, "application/pdf"));
        when(storage.storeBytes(eq(INCIDENT), any(), eq("application/pdf"))).thenReturn("incidents/10/masked");

        service.runOnce();

        verify(version).attachMaskedCopy("incidents/10/masked", "application/pdf");
        verify(job).complete(any(), any(), any(), any());
    }

    @Test
    void 사본_생성이_실패해도_읽기는_성공하고_키는_비워_둔다() {
        when(documentMasker.mask(FILE, LINES)).thenThrow(new IllegalStateException("렌더링 실패"));

        service.runOnce();

        verify(version).completeExtraction(any(), any());
        verify(version, never()).attachMaskedCopy(any(), any());
        verify(job).complete(any(), any(), any(), any());
    }

    @Test
    void 읽는_사이_서류가_지워졌으면_방금_저장한_사본을_지운다() {
        when(documentMasker.mask(FILE, LINES)).thenReturn(new DocumentMasker.MaskedCopy(new byte[] {9}, "application/pdf"));
        when(storage.storeBytes(eq(INCIDENT), any(), any())).thenAnswer(call -> {
            when(versions.findById(VERSION)).thenReturn(Optional.empty());
            return "incidents/10/masked";
        });

        service.runOnce();

        verify(storage).delete("incidents/10/masked");
        verify(version, never()).attachMaskedCopy(any(), any());
    }

    @Test
    void 같은_파일을_복사할_때_사본도_새_키로_복사한다() {
        var source = mock(EvidenceVersion.class);
        when(source.getId()).thenReturn(7L);
        when(source.getExtractedChunks()).thenReturn("{\"fragments\":[]}");
        when(source.getMaskedChunks()).thenReturn("{\"fragments\":[{\"seq\":1,\"text\":\"masked\"}]}");
        when(source.getMaskedStorageKey()).thenReturn("incidents/10/source-masked");
        when(source.getMaskedMimeType()).thenReturn("image/png");
        when(evidences.findFirstByEvidenceFile_Incident_IdAndSha256AndExtractionStatusAndIdNotOrderByIdAsc(
                anyLong(), any(), any(), anyLong())).thenReturn(Optional.of(source));
        when(storage.load("incidents/10/source-masked")).thenReturn(new ByteArrayResource(new byte[] {5, 6}));
        when(storage.storeBytes(INCIDENT, new byte[] {5, 6}, "image/png")).thenReturn("incidents/10/copied-masked");

        service.runOnce();

        verify(version).attachMaskedCopy("incidents/10/copied-masked", "image/png");
        verify(documentMasker, never()).mask(any(), any());
        assertThat("incidents/10/copied-masked").isNotEqualTo(source.getMaskedStorageKey());
    }
}
