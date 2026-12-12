package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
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
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.dto.CaseKnown;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private TransactionRepository transactions;
    private CaseKnownReader knownReader;
    private UploadPrecheckQueryService service;
    private final List<OutgoingTransactionProjection> selected = new ArrayList<>();
    private final List<EvidenceVersion> latest = new ArrayList<>();
    private final Map<Long, EvidenceVersion> byId = new HashMap<>();
    private final List<AiJob> jobs = new ArrayList<>();

    @BeforeEach
    void setUp() {
        incidents = mock(IncidentRepository.class);
        consents = mock(ApplicationConsentRepository.class);
        evidences = mock(AiEvidenceRepository.class);
        jobRepository = mock(AiJobRepository.class);
        transactions = mock(TransactionRepository.class);
        knownReader = mock(CaseKnownReader.class);
        when(knownReader.read(INCIDENT)).thenReturn(new CaseKnown(List.of(), "홍길순", "010-0000-0000", null, null,
                List.of("111-22-333333"), List.of(), List.of()));
        service = new UploadPrecheckQueryService(incidents, consents, evidences, jobRepository, transactions, knownReader);
        when(transactions.findSelectedOutgoing(INCIDENT)).thenReturn(selected);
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
        byId.put(versionId, version);
    }

    /** 고객이 서류 버전의 내용을 확인한 상태로 만든다. */
    private void confirmed(long versionId) {
        var confirmation = new CustomerConfirmation(LocalDateTime.of(2026, 12, 7, 10, 0),
                List.of(new CustomerConfirmation.Field("name", "성명", "홍길순", false)));
        when(byId.get(versionId).getCustomerConfirmation()).thenReturn(confirmation.toJson());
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
    void 필수_서류_세_종류만_서류_파일마다_보인다() {
        version(1, 101, "RELIEF_APPLICATION", "PENDING", PDF);
        version(2, 102, "INCIDENT_CONFIRMATION", "PENDING", PDF);
        version(3, 103, "ID_CARD", "DONE", PDF);
        version(4, 104, "EVIDENCE", "DONE", PDF);

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.externalAiConsented()).isTrue();
        assertThat(report.evidences()).extracting(Item::evidenceFileId).containsExactly(1L, 2L, 3L);
        assertThat(report.evidences()).extracting(Item::evidenceVersionId).containsExactly(101L, 102L, 103L);
        assertThat(report.evidences()).extracting(Item::documentType)
                .containsExactly("RELIEF_APPLICATION", "INCIDENT_CONFIRMATION", "ID_CARD");
    }

    @Test
    void 앱이_만들어_올린_신청서_PDF는_점검과_확인_대상에서_뺀다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        when(latest.get(0).getOriginalName()).thenReturn("피해구제신청서-0123456789abcdef.pdf");
        version(2, 102, "RELIEF_APPLICATION", "DONE", PDF);
        when(latest.get(1).getOriginalName()).thenReturn("신청서 원본.pdf");

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).extracting(Item::evidenceFileId).containsExactly(2L);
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
    void 장애로_읽기나_점검에_실패하면_점검_불가이고_확인하기_전에는_넘어갈_수_없다() {
        version(1, 101, "RELIEF_APPLICATION", "FAILED", PDF);
        readFailed(101, JobError.READ_ERROR);
        version(2, 102, "INCIDENT_CONFIRMATION", "FAILED", PDF);
        readFailed(102, JobError.INTERNAL_ERROR);
        version(3, 103, "RELIEF_APPLICATION", "DONE", PDF);
        precheckJob(103).fail(JobError.INTERNAL_ERROR, null, "{\"error\": \"내부 오류\"}", LocalDateTime.now());

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).allSatisfy(item -> {
            assertThat(item.status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
            assertThat(item.notices()).extracting(PrecheckMessage::code).containsExactly(PrecheckNotice.AUTO_CHECK_UNAVAILABLE.name());
            // 내부 오류 내용은 고객에게 내보내지 않는다
            assertThat(item.notices().getFirst().message()).doesNotContain("내부 오류");
            // 읽기 실패여도 고객이 직접 입력할 수 있게 칸은 비어 있는 채로 준다
            assertThat(item.fields()).isNotEmpty().extracting(ConfirmationField::value).containsOnlyNulls();
        });
    }

    @Test
    void 점검_불가인_서류도_고객이_확인하면_넘어갈_수_있다() {
        version(1, 101, "RELIEF_APPLICATION", "FAILED", PDF);
        readFailed(101, JobError.READ_ERROR);

        assertThat(service.read(CUSTOMER, INCIDENT).evidences().getFirst().canProceed()).isFalse();
        confirmed(101);
        assertThat(service.read(CUSTOMER, INCIDENT).evidences().getFirst().canProceed()).isTrue();
    }

    @Test
    void 점검_결과의_통과_안내와_막힌_이유를_그대로_보인다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(),
                List.of(new PrecheckMessage(PrecheckNotice.NAME_MISMATCH.name(), "이름이 다릅니다"))));
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.BLOCKED,
                List.of(new PrecheckMessage(PrecheckReason.WRONG_DOCUMENT.name(), "다른 서류로 보입니다")), List.of()));

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        Item passed = report.evidences().get(0);
        assertThat(passed.status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(passed.notices()).containsExactly(new PrecheckMessage("NAME_MISMATCH", "이름이 다릅니다"));
        Item blocked = report.evidences().get(1);
        assertThat(blocked.status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(blocked.canProceed()).isFalse();
        assertThat(blocked.reasons()).containsExactly(new PrecheckMessage("WRONG_DOCUMENT", "다른 서류로 보입니다"));
        assertThat(report.canProceed()).isFalse();
    }

    @Test
    void 통과해도_고객이_확인하기_전에는_서류별로도_전체로도_넘어갈_수_없다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences().getFirst().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(report.evidences().getFirst().confirmation()).isNull();
        assertThat(report.evidences().getFirst().canProceed()).isFalse();
        assertThat(report.canProceed()).isFalse();
    }

    @Test
    void 확인했어도_점검이_막았으면_넘어갈_수_없고_점검_중이면_넘어갈_수_있다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.BLOCKED,
                List.of(new PrecheckMessage(PrecheckReason.WRONG_DOCUMENT.name(), "다른 서류로 보입니다")), List.of()));
        confirmed(101);
        version(2, 102, "INCIDENT_CONFIRMATION", "PENDING", PDF);

        assertThat(service.read(CUSTOMER, INCIDENT).evidences()).extracting(Item::canProceed).containsExactly(false, false);
        confirmed(102);
        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);

        assertThat(report.evidences()).extracting(Item::status).containsExactly(PrecheckStatus.BLOCKED, PrecheckStatus.CHECKING);
        // 점검이 끝나지 않았어도 확인했으면 넘어간다. 나중에 다른 서류로 끝나면 위처럼 막힌다.
        assertThat(report.evidences()).extracting(Item::canProceed).containsExactly(false, true);
    }

    @Test
    void 필수_서류_세_종류가_모두_있고_모두_확인했을_때만_다음_버튼이_켜진다() {
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();

        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        confirmed(101);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        confirmed(102);
        // 신분증 종류가 아예 없다
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();

        version(3, 103, "ID_CARD", "DONE", PDF);
        precheckDone(103, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();

        confirmed(103);
        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);
        assertThat(report.canProceed()).isTrue();
        assertThat(report.evidences()).allSatisfy(item -> assertThat(item.canProceed()).isTrue());
        assertThat(report.evidences().getFirst().confirmation().fields()).extracting(CustomerConfirmation.Field::value).containsExactly("홍길순");
    }

    @Test
    void 필수_서류가_없으면_갈_수_없다() {
        version(4, 104, "EVIDENCE", "DONE", PDF);

        assertThat(service.read(CUSTOMER, INCIDENT).evidences()).isEmpty();
        assertThat(service.read(CUSTOMER, INCIDENT).canProceed()).isFalse();
    }

    @Test
    void 읽은_줄에서_칸_값을_계산해_주고_못_읽은_칸은_null이다() {
        version(3, 103, "ID_CARD", "DONE", PDF);
        var lines = List.of(new ReadLine(1, new Bbox(0.17, 0.34, 0.10, 0.05), "김우리"),
                new ReadLine(1, new Bbox(0.17, 0.41, 0.24, 0.05), "900512-2123456"));
        when(latest.getFirst().getExtractedChunks()).thenReturn(ChunkJson.extracted(new ReadResult(lines, "PDF_TEXT", 0)));

        var fields = service.read(CUSTOMER, INCIDENT).evidences().getFirst().fields();

        assertThat(fields).extracting(ConfirmationField::key, ConfirmationField::value)
                .containsExactly(tuple("name", "김우리"), tuple("birthDate", "1990-05-12"), tuple("issueDate", null));
    }

    @Test
    void 동의가_없어도_칸_구조는_주지만_확인할_수_없는_상태다() {
        when(consents.existsByIncident_IdAndConsentType(INCIDENT, ConsentType.EXTERNAL_AI.name())).thenReturn(false);
        version(3, 103, "ID_CARD", "PENDING", PDF);
        confirmed(103);

        Item item = service.read(CUSTOMER, INCIDENT).evidences().getFirst();

        assertThat(item.status()).isEqualTo(PrecheckStatus.NOT_CONSENTED);
        assertThat(item.canProceed()).isFalse();
    }

    @Test
    void 읽기_실패한_서류를_다시_돌리는_중이면_점검_불가가_아니라_점검_중이다() {
        version(1, 101, "ID_CARD", "FAILED", PDF);
        jobs.add(new AiJob(INCIDENT, JobType.READ, "fp", JobKeys.readKey(101), "{}", "h"));

        assertThat(service.read(CUSTOMER, INCIDENT).evidences().getFirst().status()).isEqualTo(PrecheckStatus.CHECKING);
    }

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 15, 10, 30);
    private static final String MISMATCH = PrecheckNotice.TRANSACTION_MISMATCH.name();

    private void selectedTransfer(String bank, String account, long amount) {
        OutgoingTransactionProjection t = mock(OutgoingTransactionProjection.class);
        when(t.getCounterpartyBank()).thenReturn(bank);
        when(t.getCounterpartyAccount()).thenReturn(account);
        when(t.getAmount()).thenReturn(BigDecimal.valueOf(amount));
        when(t.getOccurredAt()).thenReturn(AT);
        selected.add(t);
    }

    /** 확인원에서 받는 계좌와 금액을 읽은 값으로 만든다(읽은 이체 1건, 피해금액 같은 금액). */
    private void policeRead(long versionId, String account, String amount) {
        var lines = List.of(
                new ReadLine(1, new Bbox(0.10, 0.20, 0.5, 0.02), "피해금액 금 " + amount + "원정"),
                new ReadLine(1, new Bbox(0.10, 0.30, 0.8, 0.02), "피해자 명의 가나은행 계좌(1111-22-333333)에서 KB다라은행 " + account
                        + "(예금주 박사기)로 " + amount + "원을 이체하게 하여 편취하였다는 신고임."));
        when(byId.get(versionId).getExtractedChunks()).thenReturn(ChunkJson.extracted(new ReadResult(lines, "PDF_TEXT", 0)));
    }

    private void confirmedWith(long versionId, String... keyValues) {
        List<CustomerConfirmation.Field> fields = new ArrayList<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            fields.add(new CustomerConfirmation.Field(keyValues[i], keyValues[i], keyValues[i + 1], true));
        }
        when(byId.get(versionId).getCustomerConfirmation())
                .thenReturn(new CustomerConfirmation(LocalDateTime.of(2026, 12, 7, 10, 0), fields).toJson());
    }

    private static final PrecheckVerdict PASSED_WITH_NAME = new PrecheckVerdict(PrecheckStatus.PASSED, List.of(),
            List.of(new PrecheckMessage(PrecheckNotice.NAME_MISMATCH.name(), "이름이 다릅니다")));

    private Item policeItem() {
        return service.read(CUSTOMER, INCIDENT).evidences().getFirst();
    }

    @Test
    void 읽은_값이_고른_거래와_다르면_거래_불일치_안내가_맨_앞에_하나_붙는다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, PASSED_WITH_NAME);
        policeRead(102, "220-456-789012", "4,000,000");

        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH, "NAME_MISMATCH");
    }

    @Test
    void 읽은_값이_고른_거래와_맞으면_안내가_없다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        policeRead(102, "220-456-789012", "3,000,000");

        assertThat(policeItem().notices()).isEmpty();
    }

    @Test
    void 고객이_고쳐_고른_거래와_같아지면_안내가_사라진다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        policeRead(102, "220-456-789012", "4,000,000");
        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH);

        confirmedWith(102, "damageAmount", "3000000", "transfer1Bank", "다라은행", "transfer1Account", "220-456-789012",
                "transfer1Amount", "3000000");

        assertThat(policeItem().notices()).isEmpty();
    }

    @Test
    void 고객이_고친_값이_여전히_다르면_안내가_남는다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        policeRead(102, "220-456-789012", "3,000,000");
        confirmedWith(102, "transfer1Account", "999-000-111111", "transfer1Amount", "3000000");

        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH);
    }

    @Test
    void 확인값의_금액에_쉼표가_있어도_같은_금액이면_안내가_없다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        confirmedWith(102, "damageAmount", "3,000,000", "transfer1Account", "220-456-789012", "transfer1Amount", "3,000,000");

        assertThat(policeItem().notices()).isEmpty();
    }

    @Test
    void 고른_거래가_없으면_안내가_없다() {
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        policeRead(102, "220-456-789012", "4,000,000");

        assertThat(policeItem().notices()).isEmpty();
    }

    @Test
    void 저장된_결과에_옛_거래_불일치_안내가_있어도_지금_값이_맞으면_안내가_없고_다르면_하나만_있다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of(
                new PrecheckMessage(MISMATCH, "옛 안내"), new PrecheckMessage("NAME_MISMATCH", "이름이 다릅니다"))));
        policeRead(102, "220-456-789012", "3,000,000");
        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly("NAME_MISMATCH");

        policeRead(102, "220-456-789012", "4,000,000");
        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH, "NAME_MISMATCH");
    }

    private static final PrecheckVerdict PASSED_CLEAN = new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of());

    @Test
    void 확인한_이름이_고객_이름과_다르면_진행_불가이고_이름_안내와_사유가_남는다() {
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, PASSED_CLEAN);
        confirmedWith(102, "name", "김다른");

        UploadPrecheckReport report = service.read(CUSTOMER, INCIDENT);
        Item item = report.evidences().getFirst();

        assertThat(item.status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(item.canProceed()).isFalse();
        assertThat(report.canProceed()).isFalse();
        assertThat(item.reasons()).extracting(PrecheckMessage::code).containsExactly(PrecheckReason.CONFIRMED_MISMATCH.name());
        assertThat(item.reasons().getFirst().message())
                .isEqualTo("서류 내용이 고객님 정보나 고른 거래와 다릅니다. 거래를 다시 고르거나 서류 값을 고쳐 주세요.");
        assertThat(item.notices()).extracting(PrecheckMessage::code).containsExactly("NAME_MISMATCH");
    }

    @Test
    void OCR_이름은_달랐지만_확인값으로_고쳐_같아지면_이름_안내가_사라지고_진행할_수_있다() {
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, PASSED_WITH_NAME);
        confirmedWith(102, "name", "홍 길순");

        Item item = policeItem();

        assertThat(item.notices()).isEmpty();
        assertThat(item.reasons()).isEmpty();
        assertThat(item.canProceed()).isTrue();
    }

    @Test
    void 확인한_피해자_계좌가_고객_계좌에_없으면_진행_불가이고_있으면_안내가_사라진다() {
        version(1, 101, "RELIEF_APPLICATION", "DONE", PDF);
        precheckDone(101, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(),
                List.of(new PrecheckMessage(PrecheckNotice.VICTIM_ACCOUNT_MISMATCH.name(), "계좌가 다릅니다"))));
        confirmedWith(101, "name", "홍길순", "victimAccount", "999-00-000000");
        Item wrong = policeItem();
        assertThat(wrong.canProceed()).isFalse();
        assertThat(wrong.notices()).extracting(PrecheckMessage::code).containsExactly("VICTIM_ACCOUNT_MISMATCH");

        confirmedWith(101, "name", "홍길순", "victimAccount", "111-22-333333");
        Item fixed = policeItem();
        assertThat(fixed.notices()).isEmpty();
        assertThat(fixed.canProceed()).isTrue();
    }

    @Test
    void 확인한_이체_금액이_고른_거래와_다르면_진행_불가다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, PASSED_CLEAN);
        confirmedWith(102, "name", "홍길순", "transfer1Account", "220-456-789012", "transfer1Amount", "4000000");

        Item item = policeItem();

        assertThat(item.canProceed()).isFalse();
        assertThat(item.reasons()).extracting(PrecheckMessage::code).containsExactly(PrecheckReason.CONFIRMED_MISMATCH.name());
        assertThat(item.notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH);
    }

    @Test
    void 확인_전에는_안내만_하고_사유는_붙이지_않는다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, PASSED_WITH_NAME);
        policeRead(102, "220-456-789012", "4,000,000");

        Item item = policeItem();

        assertThat(item.notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH, "NAME_MISMATCH");
        assertThat(item.reasons()).isEmpty();
        assertThat(item.canProceed()).isFalse();
    }

    /** 확인원 사고개요에 이체 셋이 적혀 있다. 코드는 앞의 둘만 읽고 카카오뱅크는 놓친다. */
    private void policeReadTwoOfThree(long versionId) {
        String[] texts = {"피해금액 금14,700,000원", "(신고내용)",
                "피해자 명의 우리은행 계좌(1002-829-146375)에서 국민은행 941802-00-275816(예금주 변상철)로 6,700,000원, 하나은",
                "행 620-308815-27507(예금주 주예린)로 5,000,000원을 이체하고, 금융회사 직원을 사칭하여 대출 취소",
                "상환 명목으로 카카오뱅크 3333-27-9014462(예금주 석동훈)로 3,000,000원을 이체하게 하여 편취하였다는 신고임."};
        List<ReadLine> lines = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            lines.add(new ReadLine(1, new Bbox(0.10, 0.20 + i * 0.05, 0.8, 0.02), texts[i]));
        }
        when(byId.get(versionId).getExtractedChunks()).thenReturn(ChunkJson.extracted(new ReadResult(lines, "PDF_TEXT", 0)));
    }

    private void threeSelected() {
        selectedTransfer("국민은행", "941802-00-275816", 6_700_000L);
        selectedTransfer("하나은행", "620-308815-27507", 5_000_000L);
        selectedTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L);
    }

    @Test
    void PRECHECK_결과에_LLM이_찾은_이체가_있으면_칸에_보이고_거래_불일치_안내가_없어진다() {
        threeSelected();
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        policeReadTwoOfThree(102);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of()));
        assertThat(policeItem().notices()).extracting(PrecheckMessage::code).containsExactly(MISMATCH);

        jobs.clear();
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of(),
                List.of(new FoundTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L, 5))));

        Item item = policeItem();
        assertThat(item.fields()).extracting(ConfirmationField::key, ConfirmationField::value).contains(
                tuple("transfer2Account", "620-308815-27507"), tuple("transfer3Bank", "카카오뱅크"),
                tuple("transfer3Account", "3333-27-9014462"), tuple("transfer3Amount", "3000000"));
        assertThat(item.notices()).isEmpty();
    }

    @Test
    void 담당자_화면용_확인_칸도_같은_PRECHECK_결과의_LLM_이체를_쓴다() {
        threeSelected();
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        policeReadTwoOfThree(102);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of(),
                List.of(new FoundTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L, 5))));
        when(jobRepository.findByRequestKey(any())).thenAnswer(call -> jobs.stream()
                .filter(j -> j.getRequestKey().equals(call.getArgument(0))).findFirst());

        assertThat(service.fieldsOf(byId.get(102L))).isEqualTo(policeItem().fields());
    }

    @Test
    void 옛_결과에는_이체_필드가_없어도_빈_목록으로_읽는다() {
        threeSelected();
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        policeReadTwoOfThree(102);
        completedPrecheckWithRawResult(102, "{\"status\":\"PASSED\",\"reasons\":[],\"notices\":[]}");

        assertThat(policeItem().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(policeItem().fields()).extracting(ConfirmationField::key).doesNotContain("transfer3Account");
    }

    private AiJob completedPrecheckWithRawResult(long versionId, String resultData) {
        AiJob job = precheckJob(versionId);
        job.complete(MaskingStatus.DONE, null, resultData, LocalDateTime.now());
        return job;
    }

    @Test
    void 막힌_서류와_동의_없는_서류는_거래를_비교하지_않는다() {
        selectedTransfer("다라은행", "220-456-789012", 3_000_000L);
        version(2, 102, "INCIDENT_CONFIRMATION", "DONE", PDF);
        precheckDone(102, new PrecheckVerdict(PrecheckStatus.BLOCKED,
                List.of(new PrecheckMessage(PrecheckReason.WRONG_DOCUMENT.name(), "다른 서류로 보입니다")), List.of()));
        policeRead(102, "220-456-789012", "4,000,000");
        assertThat(policeItem().notices()).isEmpty();

        when(consents.existsByIncident_IdAndConsentType(INCIDENT, ConsentType.EXTERNAL_AI.name())).thenReturn(false);
        assertThat(policeItem().notices()).isEmpty();
    }
}
