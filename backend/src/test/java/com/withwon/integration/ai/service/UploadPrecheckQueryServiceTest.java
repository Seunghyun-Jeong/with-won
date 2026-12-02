package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

// 서류별 점검 상태를 큐 상태(READ, PRECHECK 작업)와 동의 행에서 정하는 규칙. DB 없이 본다.
class UploadPrecheckQueryServiceTest {

    private static final long CUSTOMER = 7L;
    private static final long INCIDENT = 10L;
    private static final String PDF = "application/pdf";

    private IncidentRepository incidents;
    private ApplicationConsentRepository consents;
    private AiEvidenceRepository evidences;
    private AiJobRepository jobRepository;
    private UploadPrecheckQueryService service;
    private final List<EvidenceVersion> latest = new ArrayList<>();
    private final List<AiJob> jobs = new ArrayList<>();

    @BeforeEach
    void setUp() {
        incidents = mock(IncidentRepository.class);
        consents = mock(ApplicationConsentRepository.class);
        evidences = mock(AiEvidenceRepository.class);
        jobRepository = mock(AiJobRepository.class);
        service = new UploadPrecheckQueryService(incidents, consents, evidences, jobRepository);
        when(incidents.findByIdAndCustomer_Id(INCIDENT, CUSTOMER)).thenReturn(java.util.Optional.of(mock(Incident.class)));
        when(consents.existsByIncident_IdAndConsentType(INCIDENT, ConsentType.EXTERNAL_AI.name())).thenReturn(true);
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(latest);
        when(jobRepository.findAllByRequestKeyIn(any())).thenAnswer(call -> {
            Collection<String> keys = call.getArgument(0);
            return jobs.stream().filter(j -> keys.contains(j.getRequestKey())).toList();
        });
    }

    /** 서류 파일 fileId의 최신 버전 versionId를 더한다. */
    private void version(long fileId, long versionId, String documentType, String extraction, String mime) {
        EvidenceFile file = mock(EvidenceFile.class);
        when(file.getId()).thenReturn(fileId);
        when(file.getDocumentType()).thenReturn(documentType);
        EvidenceVersion version = mock(EvidenceVersion.class);
        when(version.getId()).thenReturn(versionId);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getExtractionStatus()).thenReturn(extraction);
        when(version.getMimeType()).thenReturn(mime);
        when(version.getSha256()).thenReturn("sha-" + versionId);
        latest.add(version);
    }

    private void readFailed(long versionId, JobError error) {
        AiJob job = new AiJob(INCIDENT, JobType.READ, "fp", JobKeys.readKey(versionId), "{}", "h");
        job.fail(error, null, null, LocalDateTime.now());
        jobs.add(job);
    }

    private AiJob precheckJob(long versionId) {
        String fingerprint = JobKeys.precheckFingerprint(UploadPrecheckService.inputVersion(), "sha-" + versionId);
        AiJob job = new AiJob(INCIDENT, JobType.PRECHECK, fingerprint, JobKeys.precheckKey(versionId, fingerprint), "{}", "h");
        jobs.add(job);
        return job;
    }

    private void precheckDone(long versionId, PrecheckVerdict verdict) {
        precheckJob(versionId).complete(MaskingStatus.DONE, null, JsonMapper.shared().writeValueAsString(verdict), LocalDateTime.now());
    }

    @Test
    void 본인_사건이_아니면_찾지_못한_사건으로_막는다() {
        assertThatThrownBy(() -> service.read(99L, INCIDENT)).isInstanceOf(IncidentNotFoundException.class);

        verifyNoInteractions(evidences, jobRepository);
    }

    @Test
    void 동의_행이_없으면_대상_서류는_모두_동의_없음이고_다음으로_갈_수_없다() {
        when(consents.existsByIncident_IdAndConsentType(INCIDENT, ConsentType.EXTERNAL_AI.name())).thenReturn(false);
        version(1, 101, "RELIEF_APPLICATION", "PENDING", PDF);

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.externalAiConsented()).isFalse();
        assertThat(report.canProceed()).isFalse();
        Item item = report.evidences().getFirst();
        assertThat(item.status()).isEqualTo(PrecheckStatus.NOT_CONSENTED);
        assertThat(item.canProceed()).isFalse();
        assertThat(item.reasons()).extracting(PrecheckMessage::code).containsExactly(PrecheckReason.NOT_CONSENTED.name());
        assertThat(item.reasons().getFirst().message()).isNotBlank();
    }

    @Test
    void 대상_두_종류만_서류_파일마다_보인다() {
        version(1, 101, "RELIEF_APPLICATION", "PENDING", PDF);
        version(2, 102, "INCIDENT_CONFIRMATION", "PENDING", PDF);
        version(3, 103, "ID_CARD", "DONE", PDF);
        version(4, 104, "EVIDENCE", "DONE", PDF);

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.externalAiConsented()).isTrue();
        assertThat(report.evidences()).extracting(Item::evidenceFileId).containsExactly(1L, 2L);
        assertThat(report.evidences()).extracting(Item::evidenceVersionId).containsExactly(101L, 102L);
        assertThat(report.evidences()).extracting(Item::documentType).containsExactly("RELIEF_APPLICATION", "INCIDENT_CONFIRMATION");
    }

    @Test
    void 읽는_중이거나_점검_작업이_끝나지_않았으면_점검_중이다() {
        version(1, 101, "RELIEF_APPLICATION", "PENDING", PDF);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckJob(102);

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).extracting(Item::status).containsExactly(PrecheckStatus.CHECKING, PrecheckStatus.CHECKING);
        assertThat(report.canProceed()).isFalse();
    }

    @Test
    void 글자가_없거나_지원하지_않는_파일이면_못_읽음으로_막는다() {
        version(1, 101, "RELIEF_APPLICATION", "FAILED", PDF);
        readFailed(101, JobError.EMPTY_TEXT);
        version(2, 102, "INCIDENT_CONFIRMATION", "FAILED", PDF);
        readFailed(102, JobError.UNSUPPORTED_FILE);
        // 녹음 같은 형식은 READ 작업이 만들어지지 않고 PENDING으로 남는다
        version(3, 103, "RELIEF_APPLICATION", "PENDING", "audio/mpeg");

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).allSatisfy(item -> {
            assertThat(item.status()).isEqualTo(PrecheckStatus.BLOCKED);
            assertThat(item.canProceed()).isFalse();
            assertThat(item.reasons()).extracting(PrecheckMessage::code).containsExactly(PrecheckReason.UNREADABLE.name());
            assertThat(item.reasons().getFirst().message()).isNotBlank();
        });
    }

    @Test
    void 장애로_읽기나_점검에_실패하면_점검_불가이고_넘어갈_수_있다() {
        version(1, 101, "RELIEF_APPLICATION", "FAILED", PDF);
        readFailed(101, JobError.READ_ERROR);
        version(2, 102, "INCIDENT_CONFIRMATION", "FAILED", PDF);
        readFailed(102, JobError.INTERNAL_ERROR);
        version(3, 103, "RELIEF_APPLICATION", "DONE", PDF);
        precheckJob(103).fail(JobError.INTERNAL_ERROR, null, "{\"error\": \"내부 오류\"}", LocalDateTime.now());

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).allSatisfy(item -> {
            assertThat(item.status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
            assertThat(item.canProceed()).isTrue();
            assertThat(item.notices()).extracting(PrecheckMessage::code).containsExactly(PrecheckNotice.AUTO_CHECK_UNAVAILABLE.name());
            // 내부 오류 내용은 고객에게 내보내지 않는다
            assertThat(item.notices().getFirst().message()).doesNotContain("내부 오류");
        });
        assertThat(report.canProceed()).isTrue();
    }

    @Test
    void 점검_결과의_통과_안내와_막힌_이유를_그대로_보인다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(),
                List.of(new PrecheckMessage(PrecheckNotice.NAME_MISMATCH.name(), "이름이 다릅니다"))));
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.BLOCKED,
                List.of(new PrecheckMessage(PrecheckReason.MISSING_FIELDS.name(), "사건번호를 읽지 못했습니다")), List.of()));

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        Item passed = report.evidences().get(0);
        assertThat(passed.status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(passed.canProceed()).isTrue();
        assertThat(passed.notices()).containsExactly(new PrecheckMessage("NAME_MISMATCH", "이름이 다릅니다"));
        Item blocked = report.evidences().get(1);
        assertThat(blocked.status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(blocked.canProceed()).isFalse();
        assertThat(blocked.reasons()).containsExactly(new PrecheckMessage("MISSING_FIELDS", "사건번호를 읽지 못했습니다"));
        assertThat(report.canProceed()).isFalse();
    }

    @Test
    void 대상_서류가_모두_갈_수_있을_때만_다음_버튼이_켜진다() {
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();

        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isTrue();

        version(2, 102, "INCIDENT_CONFIRMATION", "PENDING", PDF);
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();
    }

    @Test
    void 대상_서류가_없으면_갈_수_없다() {
        version(3, 103, "ID_CARD", "DONE", PDF);

        assertThat(service.read(CUSTOMER, INCIDENT).evidences()).isEmpty();
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();
    }
}
