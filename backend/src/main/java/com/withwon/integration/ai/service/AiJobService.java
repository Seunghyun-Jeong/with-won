package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobNotFoundException;
import com.withwon.domain.ai.AiJobNotRetryableException;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.AiJobRequestInvalidException;
import com.withwon.domain.ai.AnalysisScope;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.EvidenceStillReadingException;
import com.withwon.domain.ai.ExtractionStatus;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.service.CompensationCheckItemService;
import com.withwon.global.util.Hashes;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.AiJobRequest;
import com.withwon.integration.ai.dto.CaseKnown;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.client.TransientCallException;
import com.withwon.integration.ai.dto.LlmCall;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskInput;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.MaskResult;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.service.AnalysisRows.FragmentRef;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 분석 작업 관리(직원-4). ai_jobs 테이블이 큐다. 폴러가 주기적으로 runOnce를 부르고, 테스트도 runOnce를 직접 부른다.
 * 처리 순서는 텍스트 추출(OCR, PDF 텍스트 레이어) → 마스킹(코드) → 분석 작업 다섯(LLM: 타임라인, 요약, 서류 점검, 태깅, 사건 분류)이다.
 * 코드 검증은 각 작업 서비스가, 담당자 확정은 사람이 한다.
 *
 * <p>서류 분류(CLASSIFY, 직원-5)는 분석 다섯과 따로 돈다. 서류 버전 하나의 READ가 성공하면 그 서류가 기타 증빙(EVIDENCE)이고 담당자가 고친 적이 없을 때 READ와 같은 트랜잭션에서
 * 작업을 만든다. 분석 다섯은 분류를 기다리지 않는다(분류는 종류를 제안할 뿐 분석 입력을 바꾸지 않는다). 마스킹된 줄이 하나도 없는 서류는 분석 입력 고르기(select)와 같은 규칙으로
 * 작업을 만들지 않는다. READ가 끝난 서류 버전의 마스킹된 줄은 바뀌지 않아 돌 때 다시 검사하지 않는다. 돌기 전에 담당자가 종류를 고쳤으면 LLM을 부르지 않고 DONE으로 끝내며
 * 결과 행은 만들지 않는다(사람의 결정이 먼저). 결과는 서류 종류 제안이라 evidence_files.document_type을 바꾸지 않는다(ClassifyService).
 *
 * <p>업로드 사전 점검(PRECHECK, 피해-27)도 분류처럼 따로 돈다. 신청서나 확인원 서류 버전의 READ가 성공하면 READ와 같은 트랜잭션에서 작업을 만든다.
 * 결과는 작업의 result_data에만 두고(표를 더하지 않음) 담당자 분석 입력에는 섞지 않는다. 분석은 READ 결과만 쓴다.
 *
 * <p>READ는 서류 원본을 CLOVA(외부 AI)로 보내므로 그 사건에 외부 AI 동의 행(ConsentType.EXTERNAL_AI)이 있을 때만 만든다. 동의가 없으면 작업이 없는
 * 채로 PENDING에 두고, 동의가 나중에 생기면 다음 폴링에서 만들어진다. 같은 사건에 같은 파일(sha256)을 이미 읽은 서류 버전이 있으면 CLOVA를
 * 부르지 않고 그 추출 결과와 마스킹된 글을 복사해 끝낸다. 같은 사건이라 가명 라벨도 그대로 맞고, 고객이 같은 파일을 다시 올려도 비용이 들지 않는다.
 *
 * <p>브로커, @Async, JobRunr나 Quartz를 쓰지 않았다. 재시작 때 작업이 유실되고, 인프라가 늘고, 팀원 스키마에 테이블을 더해야 해서다.
 *
 * <p>워커는 하나이고 작업을 차례로 처리한다. CLOVA OCR 권장 호출 속도(초당 1건)가 저절로 지켜지고, 같은 사건의 마스킹이 차례로 돌아
 * 가명 라벨 번호가 꼬이지 않는다(라벨은 앞 서류가 매긴 것을 이어받는다). 워커를 늘리려면 사건 단위 락이 먼저 필요하다.
 *
 * <p>작업은 UPDATE ... WHERE status='QUEUED'로 선점하고 바뀐 행이 1일 때만 처리한다. OCR과 LLM 호출은 DB 트랜잭션 밖에서 하고
 * 결과 저장만 짧은 트랜잭션으로 한다(호출이 오래 걸려도 DB 커넥션과 락을 잡고 있지 않는다).
 *
 * <p>작업은 DB 상태를 보고 만든다. PENDING이고 지원 형식(PDF, PNG, JPG)이며 READ 작업이 아직 없는 서류 버전마다 READ를 만든다.
 * 녹음, 카톡 같은 다른 형식은 작업을 만들지 않고 PENDING으로 둔다. 읽기(READ), 분류, 사전 점검은 사건이 DRAFT인지 보지 않는다(연동 작업에서 붙임).
 * 제출한 사건(DRAFT가 아님)의 텍스트 추출이 모두 끝나면 서류들로 TIMELINE, SUMMARY, DOC_CHECK, TAGGING, FRAUD_TYPE을 만든다. 담당자 분석은 제출 시점의 서류 버전만 쓰고
 * 사전 점검 결과는 섞지 않는다. 서류를 다 읽은 뒤 제출하면 READ가 끝나는 계기가 없어서 runOnce가 분석 작업이 없는 사건을 찾아 만든다.
 * 종류를 새로 더한 뒤에도 이미 분석을 끝낸 사건(과거 사건 25건 포함)에 새 종류가 생기도록, 찾는 기준은 "분석 종류 중 작업이 없는 종류가 있는 사건"이고 없는 종류만 만든다.
 * 이미 있는 종류는 다시 만들지 않는다. 과거 시드의 request_key 형식이 지금 계산과 다를 수 있어 key 비교에 맡기면 같은 분석을 또 돌린다.
 * 서류는 종류와 sha256 순으로 정렬해 LLM에 보내고(select), request_key에 모델과 정렬된 서류 목록을 넣는다. 같은 입력이면 같은 키라
 * 같은 request_key의 작업이 있으면 만들지 않아, 같은 서류를 같은 프롬프트와 모델로 다시 분석하지 않고 저장한 결과를 쓴다.
 *
 * <p>분석을 종류마다 작업과 결과 행(ai_analysis_versions)으로 나눈 이유: 결과 행은 ai_job_id가 UNIQUE라 작업 하나에 묶인다. 작업을 나누면
 * 실패와 재시도가 작업마다 따로라 직원-8 코드를 그대로 쓰고, 하나가 실패해도 이미 성공한 결과는 자기 행에 저장돼 있어 다시 부르지 않는다(비용).
 * 프롬프트를 바꾼 작업만 fingerprint가 바뀌어 그 작업만 다시 돈다. review_status도 결과마다 따로다(타임라인 확정과 태깅 판정은 화면이 다르다).
 * 대신 version_no는 사건 안에서 종류를 가리지 않고 늘어나는 순번이고, 종류는 analysis_data.type, 같은 서류 묶음인지는 analysis_data.evidenceVersionIds로 안다.
 *
 * <p>작업이 대기하는 사이 고객이 작성 중(DRAFT)인 서류를 지워 입력 서류 버전이 없어지면, 읽기와 분류와 사전 점검은 건너뛰고 DONE으로 끝낸다
 * (result_data의 skipped, 결과 행 없음). 고객이 직접 지운 것은 실패가 아니고, 종류가 바뀐 서류를 건너뛰는 기존 방식과 결과 조회를 그대로 쓰려는 것이다.
 *
 * <p>LLM 입력은 masked_chunks만 읽어 만든다. 원문(extracted_chunks)이 LLM 쪽 코드로 갈 길이 구조적으로 없게 한 것이다.
 *
 * <p>비슷한 사례 고르기(SIMILAR)는 자율배상 신청이 있고 요약, 태깅, 사건 분류(SUMMARY, TAGGING, FRAUD_TYPE)가 모두 성공했고 SIMILAR 작업이 아직 없는 사건에 runOnce가 만든다
 * (createSimilarJobsForReady). 심사 화면에서 모든 사건이 AI 고르기 결과로 같은 모양이어야 해서다. 수법 없이 먼저 돌면 곧 입력이 바뀌므로 사건 분류까지 기다린다.
 * 판정 확정 뒤 후보가 바뀐 재실행은 자동으로 하지 않고 담당자가 화면에서 요청한다(createSimilarJob). 분석 다섯, 재분석과 따로 돈다. 입력은 요청 시점의 후보 10건 안팎과
 * 현재 사건의 해당 항목이고, request_data에 사건과 결과 버전, 결정 id만 두어 돌 때 저장된 결과를 다시 읽는다. 결과 조회(EMP-05)의 종류별 목록은 ANALYSIS_TYPES, RESULT_TYPES로 찾아 SIMILAR가 섞이지 않는다.
 *
 * <p>일시적 실패(TransientCallException: CLOVA, LLM의 시간 초과, 호출 한도 초과, 서버 오류)는 RetryPolicy 횟수까지 다시 시도한다(직원-8).
 * 워커가 하나라 안에서 sleep하면 30초 동안 다른 사건을 못 돌므로, 작업을 QUEUED로 되돌리고 다른 작업을 먼저 처리한다. 다음 시도 시각은
 * 컬럼이 없어 finished_at(이 시도가 끝난 시각)부터 간격을 센다. 형식 오류, 거절, 지원하지 않는 파일, 글자 0개는 다시 하지 않는다.
 * 마스킹 실패도 다시 하지 않는다. 같은 글로 다시 해도 같은 결과다. call_history는 시도마다 이어 붙인다.
 *
 * <p>담당자 요청 작업(직원-22, EMP-06): 담당자가 요청문과 서류 범위를 정해 TIMELINE이나 SUMMARY를 새로 만든다. 새 작업 종류를 만들지 않고 요청의
 * jobType을 그대로 job_type에 두어, 결과 조회의 종류별 최신 고르기와 outdated, 재시도의 최근 작업 거절(superseded)이 자동 작업과 같은 작업 id 규칙으로 돈다.
 * Idempotency-Key는 request_key에 둔다(JobKeys.manualKey). 내용 키 자리에 두면 같은 자료로 담당자가 다시 요청하는 재분석이 막힌다.
 * request_hash는 요청 본문의 해시다. 같은 키에 본문이 다르면 충돌로 거절하려면 키가 아니라 본문을 비교해야 해서다. 재전송은 작업의 현재 상태를 그대로 돌려준다.
 * 요청문은 API 시점이 아니라 작업이 돌 때 마스킹한다. 보유 정보와 라벨 표를 READ와 같은 곳(knownReader, labelStore)에서 읽는데, API 시점에
 * 하면 보유 정보 조회 실패(CaseKnownReader)가 담당자에게 500으로 나간다. 작업이면 INTERNAL_ERROR로 실패하고 다시 돌릴 수 있다. 원문은
 * request_data(은행 안 DB)에만 있고 LLM 입력과 call_history에는 마스킹된 글만 간다. 요청문에서 새로 생긴 라벨은 저장하지 않고 버린다(MaskService.maskInstruction).
 * LabelLinker에는 기존 라벨만 넘기므로 요청문에만 있는 라벨이 결과에 나오면 NEEDS_CHECK가 되는데, 요청문은 근거가 아니라서 맞는 동작이다.
 * 알려진 한계: CASE는 읽는 중인 서류가 있으면 409로 막는다. 그대로 만들면 그 서류가 조용히 빠지고, 읽기가 끝날 때 자동 분석이 더 큰 작업 id로
 * 새 버전을 만들어 요청문을 반영한 결과가 곧바로 이전 버전이 되기 때문이다. 재분석 뒤에 새 서류가 오는 경우와 EVIDENCE 범위(담당자가 범위를 직접 골라
 * 막지 않음)에서는 같은 이유로 요청문을 반영한 결과가 이전 버전이 될 수 있다.
 */
@Service
public class AiJobService {

    private static final Logger log = LoggerFactory.getLogger(AiJobService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** 비슷한 사례 고르기를 자동으로 만들기 전에 성공해야 하는 분석 종류 */
    static final List<JobType> SIMILAR_PREREQUISITES = List.of(JobType.SUMMARY, JobType.TAGGING, JobType.FRAUD_TYPE);
    static final Duration SIMILAR_SCAN_INTERVAL = Duration.ofMinutes(1);
    public static final List<String> READABLE_MIME_TYPES = List.of("application/pdf", "image/png", "image/jpeg");

    private final AiJobRepository jobs;
    private final AiEvidenceRepository evidences;
    private final EvidenceVersionRepository versions;
    private final IncidentRepository incidents;
    private final AiAnalysisVersionRepository analyses;
    private final TimelineEventRepository timelineEvents;
    private final EvidenceStorage storage;
    private final ReadService reader;
    private final DocumentMasker documentMasker;
    private final MaskService masker;
    private final CaseKnownReader knownReader;
    private final MaskLabelStore labelStore;
    private final TimelineService timeline;
    private final SummaryService summary;
    private final DocCheckService docCheck;
    private final TaggingService tagging;
    private final FraudTypeService fraudType;
    private final SimilarCaseService similar;
    private final SimilarCaseFinder similarFinder;
    private final CompensationCheckItemService checkItems;
    private final ClassifyService classifier;
    private final UploadPrecheckService prechecker;
    private final TransactionRepository transactions;
    private final TransactionTemplate tx;
    private final LlmClient llm;
    private final RetryPolicy retry;
    private Instant lastSimilarScan;

    public AiJobService(AiJobRepository jobs, AiEvidenceRepository evidences, EvidenceVersionRepository versions,
            IncidentRepository incidents, AiAnalysisVersionRepository analyses, TimelineEventRepository timelineEvents,
            EvidenceStorage storage, ReadService reader, DocumentMasker documentMasker, MaskService masker, CaseKnownReader knownReader,
            MaskLabelStore labelStore, TimelineService timeline, SummaryService summary, DocCheckService docCheck,
            TaggingService tagging, FraudTypeService fraudType, SimilarCaseService similar, SimilarCaseFinder similarFinder, CompensationCheckItemService checkItems, ClassifyService classifier, UploadPrecheckService prechecker, TransactionRepository transactions,
            TransactionTemplate tx, LlmClient llm,
            @Value("${withwon.ai.job-queue.retry-delays}") List<Duration> retryDelays) {
        this.jobs = jobs;
        this.evidences = evidences;
        this.versions = versions;
        this.incidents = incidents;
        this.analyses = analyses;
        this.timelineEvents = timelineEvents;
        this.storage = storage;
        this.reader = reader;
        this.documentMasker = documentMasker;
        this.masker = masker;
        this.knownReader = knownReader;
        this.labelStore = labelStore;
        this.timeline = timeline;
        this.summary = summary;
        this.docCheck = docCheck;
        this.tagging = tagging;
        this.fraudType = fraudType;
        this.similar = similar;
        this.similarFinder = similarFinder;
        this.checkItems = checkItems;
        this.classifier = classifier;
        this.prechecker = prechecker;
        this.transactions = transactions;
        this.tx = tx;
        this.llm = llm;
        this.retry = new RetryPolicy(retryDelays);
    }

    /** 작업을 만들고 큐가 빌 때까지 처리한다. READ가 끝나며 생긴 분석 작업도 같은 호출에서 처리한다. */
    public void runOnce() {
        createReadJobs();
        createAnalysisJobsForSubmitted();
        createSimilarJobsIfDue(Instant.now());
        while (runNext()) {
            // 큐가 빌 때까지 차례로
        }
    }

    /** 워커가 하나라 시작할 때 RUNNING으로 남은 작업은 모두 중단된 것이다. QUEUED로 되돌려 다시 처리하게 한다. */
    public void requeueRunning() {
        Integer requeued = tx.execute(status -> jobs.requeueRunning());
        if (requeued != null && requeued > 0) {
            log.warn("RUNNING으로 남은 AI 작업 {}건을 다시 대기로 되돌림", requeued);
        }
    }

    public void runCustomerPrechecks() {
        List<AiJob> candidates = tx.execute(status -> customerPrecheckJobs(true));
        LocalDateTime now = LocalDateTime.now();
        for (AiJob job : candidates) {
            if (job.getStatus() == JobStatus.QUEUED && retry.due(job.getRetryCount(), job.getFinishedAt(), now)) {
                runJob(job);
            }
        }
    }

    public void recoverCustomerPrechecks() {
        tx.executeWithoutResult(status -> {
            var running = customerPrecheckJobs(false).stream()
                    .filter(job -> job.getStatus() == JobStatus.RUNNING).map(AiJob::getId).toList();
            if (!running.isEmpty()) jobs.requeueRunning(running);
        });
    }

    private List<AiJob> customerPrecheckJobs(boolean enqueue) {
        var targets = evidences.findCustomerPrecheckVersions(UploadPrecheckService.targetNames(),
                READABLE_MIME_TYPES, CustomerConsentPolicy.EXTERNAL_AI, CustomerConsentPolicy.EXTERNAL_AI_VERSION).stream()
                .filter(UploadPrecheckService::isTarget).toList();
        var keys = new ArrayList<String>();
        for (var version : targets) {
            long incidentId = version.getEvidenceFile().getIncident().getId();
            if (ExtractionStatus.PENDING.name().equals(version.getExtractionStatus())) {
                String key = JobKeys.readKey(version.getId());
                if (enqueue && !jobs.existsByRequestKey(key)) createReadJob(version);
                keys.add(key);
            } else {
                String key = JobKeys.precheckKey(version.getId(),
                        JobKeys.precheckFingerprint(UploadPrecheckService.inputVersion(), version.getSha256()));
                if (enqueue) createPrecheckJob(incidentId, version);
                keys.add(key);
            }
        }
        return keys.isEmpty() ? List.of() : jobs.findAllByRequestKeyIn(keys);
    }

    /**
     * FAILED 작업을 다시 돌린다. 처리는 다음 runOnce가 한다. 같은 행을 되살리는 것은 request_key가 같은 자료와 같은 프롬프트의 멱등 키라
     * 다시 돌리기도 같은 요청이기 때문이다. 새 행을 만들면 키에 접미사를 붙이고 중복 방지 두 곳(createReadJobs의 키 앞부분 조회,
     * createAnalysisJobsIfReady의 existsByRequestKey)을 고쳐야 한다. 잃는 것은 앞 실패의 error_code와 시각이고 call_history는 이어 붙인다.
     * READ는 서류가 FAILED인 채로 돌고 성공하면 completeExtraction이 DONE으로 바꾼다. 영구 실패도 막지 않는다(돌릴지는 사람이 정한다).
     *
     * <p>더 최근 작업이 있으면 재시도하지 않는다. 화면에 쓰이지 않을 결과에 LLM, CLOVA 비용만 들기 때문이다. 분석 작업은 같은 사건, 같은 종류에
     * id가 더 큰 작업이 있을 때, READ는 그 서류 버전이 파일의 최신 버전이 아닐 때, CLASSIFY와 PRECHECK는 그 서류 버전이 최신이 아니거나 같은 서류 버전에 더 최근 같은 종류 작업이 있을 때다. 큐 규칙이라 어느 호출자든 같은 검사를 받게 여기 둔다.
     */
    public void retryFailed(long jobId) {
        AiJob job = jobs.findById(jobId).orElseThrow(() -> new AiJobNotFoundException(jobId));
        if (job.getStatus() != JobStatus.FAILED) {
            throw new AiJobNotRetryableException("AI 작업 " + jobId + "이 FAILED가 아님: " + job.getStatus());
        }
        if (superseded(job)) {
            throw new AiJobNotRetryableException("AI 작업 " + jobId + "보다 최근 작업이 있어 재시도할 수 없음");
        }
        Integer requeued = tx.execute(status -> jobs.requeueFailed(jobId));
        if (requeued == null || requeued != 1) {
            throw new AiJobNotRetryableException("AI 작업 " + jobId + "의 상태가 그 사이 바뀌어 재시도할 수 없음");
        }
    }

    /**
     * 담당자가 요청한 재분석 작업을 만든다(직원-22, EMP-06). 담당자 확인은 호출하는 쪽이 먼저 한다. 처리는 다음 runOnce가 한다.
     * 순서는 같은 키 재요청 확인 → 사건 version → 입력 검증(CASE는 서류 버전을 골랐는지 400 → 읽는 중인 서류가 있으면 409)이다. 재요청 확인을 version 검사보다 먼저 하는 것은 같은 요청의 재전송(응답을 못 받고 다시 보냄)이
     * 그 사이 사건 version이 바뀌었어도 처음 결과를 받아야 해서다. 같은 키에 본문이 다르면 IdempotencyConflictException이다.
     * 동시에 두 요청이 들어와 request_key UNIQUE를 어기면 키로 다시 읽어 같은 규칙을 적용한다.
     */
    public AiJob createManualJob(long employeeId, long incidentId, String idempotencyKey, AiJobRequest request) {
        if (idempotencyKey.isBlank()) {
            throw new AiJobRequestInvalidException("Idempotency-Key가 비어 있습니다.");
        }
        String key = JobKeys.manualKey(incidentId, employeeId, idempotencyKey);
        String requestHash = Hashes.sha256(JSON.writeValueAsString(request));
        AiJob existing = jobs.findByRequestKey(key).orElse(null);
        if (existing != null) {
            return replay(existing, requestHash);
        }
        if (!incidents.findById(incidentId).orElseThrow().getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }
        try {
            return tx.execute(status -> saveManualJob(employeeId, incidentId, key, requestHash, request));
        } catch (DataIntegrityViolationException e) {
            return replay(jobs.findByRequestKey(key).orElseThrow(() -> e), requestHash);
        }
    }

    private static AiJob replay(AiJob existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException();
        }
        return existing;
    }

    private AiJob saveManualJob(long employeeId, long incidentId, String key, String requestHash, AiJobRequest request) {
        JobType type = request.jobType();
        if (!JobType.REANALYSIS_TYPES.contains(type)) {
            throw new AiJobRequestInvalidException("재분석은 " + JobType.REANALYSIS_TYPES + " 작업만 요청할 수 있습니다: " + type);
        }
        String instruction = request.instruction() == null || request.instruction().isBlank() ? null : request.instruction().strip();
        AnalysisScope scope = request.scope() == null ? AnalysisScope.CASE : request.scope();
        List<Long> ids = request.evidenceVersionIds() == null ? List.of() : request.evidenceVersionIds();
        EvidenceSelection selection = switch (scope) {
            case CASE -> {
                if (!ids.isEmpty()) {
                    throw new AiJobRequestInvalidException("사건 전체 범위(CASE)에는 서류 버전을 고를 수 없습니다.");
                }
                if (isReadingEvidence(incidentId)) {
                    throw new EvidenceStillReadingException();
                }
                yield analysisSelection(evidences.findLatestVersions(incidentId));
            }
            case EVIDENCE -> selectChosen(incidentId, ids);
        };
        if (selection.table().isEmpty()) {
            throw new AiJobRequestInvalidException("분석할 서류가 없습니다. 텍스트 추출이 끝난 서류가 있어야 합니다.");
        }
        Long base = request.baseAnalysisVersionId();
        if (base != null && !isResultOfType(base, incidentId, type)) {
            throw new AnalysisVersionNotFoundException(base);
        }
        String fingerprint = analysisFingerprint(type,
                instruction == null ? inputVersion(type) : inputVersion(type) + "\n" + instruction, selection);
        String requestData = AnalysisRows.manualRequestData(selection.evidenceVersionIds(), selection.table(), scope,
                instruction, base);
        return jobs.save(new AiJob(incidentId, type, fingerprint, key, requestData, requestHash, employeeId));
    }

    /** 담당자가 고른 서류 버전들. 이 사건의 서류가 아니거나, 중복이거나, 분석에 쓸 수 없는 서류가 있으면 400이다. */
    private EvidenceSelection selectChosen(long incidentId, List<Long> ids) {
        if (ids.isEmpty()) {
            throw new AiJobRequestInvalidException("서류 범위(EVIDENCE)에는 서류 버전을 하나 이상 골라야 합니다.");
        }
        if (ids.stream().distinct().count() != ids.size()) {
            throw new AiJobRequestInvalidException("같은 서류 버전을 두 번 골랐습니다.");
        }
        Map<Long, EvidenceVersion> byId = new LinkedHashMap<>();
        versions.findAllById(ids).forEach(v -> byId.put(v.getId(), v));
        List<EvidenceVersion> chosen = new ArrayList<>();
        for (long id : ids) {
            EvidenceVersion version = byId.get(id);
            if (version == null || !version.getEvidenceFile().getIncident().getId().equals(incidentId)) {
                throw new AiJobRequestInvalidException("이 사건의 서류 버전이 아닙니다: " + id);
            }
            chosen.add(version);
        }
        if (chosen.stream().anyMatch(AiJobService::isIdCard)) {
            throw new AiJobRequestInvalidException("신분증은 분석에 넣지 않습니다.");
        }
        EvidenceSelection selection = select(chosen);
        if (selection.evidenceVersionIds().size() != ids.size()) {
            throw new AiJobRequestInvalidException("텍스트 추출이 끝나지 않았거나 마스킹된 글이 없는 서류 버전이 있습니다.");
        }
        return selection;
    }

    /**
     * 담당자가 화면에서 요청한 비슷한 사례 AI 고르기 작업(SIMILAR)을 만든다. 담당자 확인은 호출하는 쪽이 먼저 한다. 처리는 다음 runOnce가 한다.
     * 자동 생성(createSimilarJobsForReady)이 이미 만든 사건에서 후보가 바뀐 뒤 다시 돌리는 것도 이 경로다.
     * 입력은 요청한 시점의 후보(SimilarCaseFinder)와 현재 사건의 해당 항목 코드(currentItemCodes, 확정값 우선 제안값 규칙은 호출하는 쪽이 정한다)이고,
     * request_key는 그 입력으로 만든다(similarRequestKey). 같은 키의 작업이 있으면 새로 만들지 않고
     * 그 작업을 돌려준다(성공이면 결과를 다시 쓰고, 실패면 기존 재시도 규칙 retryFailed로 담당자가 다시 돌린다). 입력이 같은 요청이 곧 같은 요청이라
     * 재분석(EMP-06)과 달리 Idempotency-Key를 받지 않는다. 현재 사건의 태깅이나 요약 결과가 없거나 비교할 사례가 없으면 SimilarCaseUnavailableException(409)이다.
     */
    public AiJob createSimilarJob(long employeeId, long incidentId, Set<String> currentItemCodes) {
        return saveSimilarJob(employeeId, incidentId, currentItemCodes);
    }

    private AiJob saveSimilarJob(Long employeeId, long incidentId, Set<String> currentItemCodes) {
        SimilarCaseFinder.Ranking ranking = similarFinder.rank(incidentId, currentItemCodes)
                .orElseThrow(() -> new SimilarCaseUnavailableException("현재 사건의 태깅 결과가 아직 없어 AI 사례 고르기를 만들 수 없습니다."));
        SimilarInputs inputs = similarFinder.inputs(ranking);
        String fingerprint = JobKeys.similarFingerprint(SimilarCaseService.PROMPT_VERSION, llm.model(), inputs);
        String key = JobKeys.analysisKey(JobType.SIMILAR, incidentId, fingerprint);
        AiJob existing = jobs.findByRequestKey(key).orElse(null);
        if (existing != null) {
            return existing;
        }
        String requestData = AnalysisRows.similarRequestData(inputs);
        try {
            return tx.execute(status -> jobs.save(new AiJob(incidentId, JobType.SIMILAR, fingerprint, key, requestData,
                    Hashes.sha256(requestData), employeeId)));
        } catch (DataIntegrityViolationException e) {
            return jobs.findByRequestKey(key).orElseThrow(() -> e);
        }
    }

    /** 사건 한 건의 비교할 사례가 없는 것은 그 사건만 건너뛰는 정상 경우라, 한 사건이 runOnce 전체를 막지 않게 사건마다 따로 잡는다. */
    // 건너뛰거나 실패한 사건은 작업이 안 생겨 매번 다시 걸리므로, 1초 폴링마다 판정 계산과 로그를 반복하지 않게 간격을 둔다.
    // 새 사건은 최대 1분 기다리지만 분석 작업이 그보다 오래 걸린다.
    void createSimilarJobsIfDue(Instant now) {
        if (lastSimilarScan != null && now.isBefore(lastSimilarScan.plus(SIMILAR_SCAN_INTERVAL))) {
            return;
        }
        lastSimilarScan = now;
        createSimilarJobsForReady();
    }

    void createSimilarJobsForReady() {
        List<Long> incidentIds = tx.execute(status -> jobs.findIncidentsReadyForSimilar(SIMILAR_PREREQUISITES, SIMILAR_PREREQUISITES.size()));
        for (long incidentId : incidentIds) {
            try {
                // 요청한 사람이 없는 자동 작업이라 requested_by는 비운다.
                saveSimilarJob(null, incidentId, checkItems.effective(incidentId).appliedItemCodes());
            } catch (SimilarCaseUnavailableException e) {
                log.debug("AI 사례 고르기 자동 생성을 건너뜀: 사건 {}, {}", incidentId, e.getMessage());
            } catch (RuntimeException e) {
                // 한 사건의 데이터 이상이 runOnce를 끊으면 READ와 분석 작업까지 큐 전체가 멈추므로 잡고 넘어간다.
                log.warn("AI 사례 고르기 자동 생성 실패: 사건 {}", incidentId, e);
            }
        }
    }

    /** 지금 후보로 만들 고르기 작업의 request_key. 가장 최근 작업의 키와 다르면 그 결과는 지난 입력으로 만든 것이다(outdated). */
    public String similarRequestKey(long incidentId, SimilarInputs inputs) {
        return JobKeys.analysisKey(JobType.SIMILAR, incidentId,
                JobKeys.similarFingerprint(SimilarCaseService.PROMPT_VERSION, llm.model(), inputs));
    }

    // 직원-23이 "전" 버전으로 쓰므로 같은 사건의 같은 종류 결과여야 한다.
    private boolean isResultOfType(long analysisVersionId, long incidentId, JobType type) {
        return analyses.findById(analysisVersionId)
                .flatMap(a -> jobs.findById(a.getAiJobId()))
                .filter(j -> j.getIncidentId() == incidentId && j.getJobType() == type).isPresent();
    }

    private boolean superseded(AiJob job) {
        if (job.getJobType() == JobType.READ) {
            return evidences.findLatestVersions(job.getIncidentId()).stream()
                    .noneMatch(v -> JobKeys.readKey(v.getId()).equals(job.getRequestKey()));
        }
        if (job.getJobType() == JobType.CLASSIFY || job.getJobType() == JobType.PRECHECK) {
            long evidenceVersionId = evidenceVersionId(job);
            return evidences.findLatestVersions(job.getIncidentId()).stream().noneMatch(v -> v.getId() == evidenceVersionId)
                    || jobs.findAllByIncidentIdAndJobTypeIn(job.getIncidentId(), List.of(job.getJobType())).stream()
                            .anyMatch(j -> j.getId() > job.getId() && evidenceVersionId(j) == evidenceVersionId);
        }
        return jobs.existsByIncidentIdAndJobTypeAndIdGreaterThan(job.getIncidentId(), job.getJobType(), job.getId());
    }

    private void createReadJobs() {
        tx.executeWithoutResult(status -> {
            for (long id : evidences.findPendingWithConsentWithoutReadJob(ExtractionStatus.PENDING.name(), READABLE_MIME_TYPES,
                    JobKeys.READ_KEY_PREFIX, ConsentType.EXTERNAL_AI.name())) {
                createReadJob(versions.findById(id).orElseThrow());
            }
        });
    }

    private void createReadJob(EvidenceVersion version) {
        long id = version.getId();
        String requestData = JSON.writeValueAsString(Map.of("evidenceVersionId", id));
        jobs.save(new AiJob(version.getEvidenceFile().getIncident().getId(), JobType.READ,
                JobKeys.readFingerprint(version.getSha256()), JobKeys.readKey(id), requestData,
                Hashes.sha256(requestData)));
    }

    /** 대기 작업 중 시각이 된 가장 오래된 것 하나를 처리한다. 재시도 간격이 안 지난 작업은 건너뛴다. 처리할 작업이 없으면 false. */
    private boolean runNext() {
        LocalDateTime now = LocalDateTime.now();
        AiJob next = jobs.findAllByStatusOrderByIdAsc(JobStatus.QUEUED).stream()
                .filter(j -> retry.due(j.getRetryCount(), j.getFinishedAt(), now)).findFirst().orElse(null);
        if (next == null) {
            return false;
        }
        runJob(next);
        return true;
    }

    private void runJob(AiJob next) {
        long id = next.getId();
        Integer claimed = tx.execute(status -> jobs.claim(id, LocalDateTime.now()));
        if (claimed == null || claimed != 1) {
            return;
        }
        AiJob job = tx.execute(status -> jobs.findById(id).orElseThrow());
        try {
            switch (job.getJobType()) {
                case READ -> read(job);
                case CLASSIFY -> classify(job);
                case PRECHECK -> precheck(job);
                case SIMILAR -> similar(job);
                default -> runAnalysis(job);
            }
        } catch (RuntimeException e) {
            log.error("AI 작업 {} 처리 중 예상하지 못한 오류 발생", id, e);
            if (job.getJobType() == JobType.READ) {
                failRead(job, evidenceVersionId(job), JobError.INTERNAL_ERROR, null, e);
            } else {
                failJob(job, JobError.INTERNAL_ERROR, null, errorData(e));
            }
        }
    }

    // ---- 텍스트 추출: 서류 버전 하나에서 텍스트를 추출하고 마스킹해 evidence_versions에 저장한다 ----

    private void read(AiJob job) {
        long evidenceVersionId = evidenceVersionId(job);
        if (copyIfAlreadyRead(job, evidenceVersionId)) {
            createAnalysisJobsIfReady(job.getIncidentId());
            return;
        }
        // 보유 정보와 기존 라벨을 OCR보다 먼저 조회한다. 조회에 실패하면 CLOVA를 부르지 않아, 이미 부른 결과를 버리고 다시 돌 때 또 부르는 일이 없다.
        // 보유 정보를 조회하지 못할 때 빈 값으로 넘기면 이름과 계좌가 그대로 나가므로 드러나게 실패시킨다(CaseKnownReader).
        CaseKnown known;
        List<MaskLabel> existing;
        try {
            existing = labelStore.labels(job.getIncidentId());
            known = knownReader.read(job.getIncidentId());
        } catch (RuntimeException e) {
            failRead(job, evidenceVersionId, JobError.INTERNAL_ERROR, null, e);
            return;
        }
        String storageKey = tx.execute(status -> versions.findById(evidenceVersionId).map(EvidenceVersion::getStorageKey).orElse(null));
        if (storageKey == null) {
            skipJob(job, deletedReason(evidenceVersionId), job.getCallHistory());
            return;
        }
        byte[] file;
        ReadResult result;
        try {
            file = storage.load(storageKey).getContentAsByteArray();
            result = reader.read(file);
        } catch (IllegalArgumentException e) {
            failRead(job, evidenceVersionId, JobError.UNSUPPORTED_FILE, null, e);
            return;
        } catch (TransientCallException e) {
            if (retry.canRetry(job.getRetryCount())) {
                log.warn("서류 버전 {} 텍스트 추출 일시적 실패, 다시 시도 {}회째 대기", evidenceVersionId, job.getRetryCount() + 1, e);
                retryLater(job, JobError.READ_ERROR, null, errorData(e));
            } else {
                failRead(job, evidenceVersionId, JobError.READ_ERROR, null, e);
            }
            return;
        } catch (IOException | RuntimeException e) {
            failRead(job, evidenceVersionId, JobError.READ_ERROR, null, e);
            return;
        }
        String history = readHistory(evidenceVersionId, result);
        if (result.lines().isEmpty()) {
            failRead(job, evidenceVersionId, JobError.EMPTY_TEXT, history, null);
            return;
        }

        MaskResult masked = masker.maskForLlm(
                result.lines().stream().map(line -> new MaskInput(null, line.text())).toList(), known, existing);
        List<String> maskedTexts = masked.texts();
        List<MaskLabel> newLabels = masked.labels().subList(existing.size(), masked.labels().size());

        MaskedCopy maskedCopy = storeMaskedCopy(job.getIncidentId(), evidenceVersionId, file, result.lines());
        tx.executeWithoutResult(status -> finishRead(job, evidenceVersionId, ChunkJson.extracted(result), ChunkJson.masked(maskedTexts),
                maskedTexts, appendHistory(job.getCallHistory(), history), labelStore.resultData(newLabels), maskedCopy));
        createAnalysisJobsIfReady(job.getIncidentId());
    }

    // 저장해 둔 마스킹 사본(개인정보를 가린 파일)의 키와 종류
    private record MaskedCopy(String storageKey, String mimeType) {
    }

    /**
     * 마스킹 사본을 만들어 저장한다. 사본이 없어도 분석은 할 수 있으므로, 실패하면 읽기를 막지 않고 사본 없이(null) 넘긴다.
     * 사본이 없는 서류는 직원 화면이 원본으로 대신하지 않고 안내를 보인다.
     */
    private MaskedCopy storeMaskedCopy(long incidentId, long evidenceVersionId, byte[] file, List<ReadLine> lines) {
        try {
            DocumentMasker.MaskedCopy copy = documentMasker.mask(file, lines);
            return new MaskedCopy(storage.storeBytes(incidentId, copy.bytes(), copy.mimeType()), copy.mimeType());
        } catch (RuntimeException e) {
            log.warn("서류 버전 {} 마스킹 사본 생성 실패, 사본 없이 읽기를 끝냄", evidenceVersionId, e);
            return null;
        }
    }

    // 키를 같이 쓰면 한쪽 서류를 지울 때 다른 쪽 사본까지 사라지므로 바이트를 새 키로 복사한다.
    private MaskedCopy copyMaskedCopy(long incidentId, EvidenceVersion source) {
        if (source.getMaskedStorageKey() == null) {
            return null;
        }
        try {
            byte[] bytes = storage.load(source.getMaskedStorageKey()).getContentAsByteArray();
            return new MaskedCopy(storage.storeBytes(incidentId, bytes, source.getMaskedMimeType()), source.getMaskedMimeType());
        } catch (IOException | RuntimeException e) {
            log.warn("서류 버전 {} 마스킹 사본 복사 실패, 사본 없이 읽기를 끝냄", source.getId(), e);
            return null;
        }
    }

    /** 읽기를 끝맺는다. 서류 버전에 결과를 저장하고 READ를 끝내고, 이어지는 분류와 사전 점검 작업을 같은 트랜잭션에서 만든다. */
    private void finishRead(AiJob job, long evidenceVersionId, String extractedChunks, String maskedChunks, List<String> maskedTexts,
            String history, String resultData, MaskedCopy maskedCopy) {
        EvidenceVersion version = versions.findById(evidenceVersionId).orElse(null);
        if (version == null) {
            // OCR을 부르는 사이 지워진 경우다. 이미 부른 호출은 기록에 남기고, 방금 저장한 사본은 가리킬 서류가 없으니 지운다.
            if (maskedCopy != null) {
                storage.delete(maskedCopy.storageKey());
            }
            skipJob(job, deletedReason(evidenceVersionId), history);
            return;
        }
        version.completeExtraction(extractedChunks, maskedChunks);
        if (maskedCopy != null) {
            version.attachMaskedCopy(maskedCopy.storageKey(), maskedCopy.mimeType());
        }
        jobs.findById(job.getId()).orElseThrow()
                .complete(ChunkJson.maskingStatus(maskedTexts), history, resultData, LocalDateTime.now());
        createClassifyJob(job.getIncidentId(), version, maskedTexts);
        createPrecheckJob(job.getIncidentId(), version);
    }

    /**
     * 같은 사건에 같은 파일(sha256)을 이미 읽은 서류 버전이 있으면 그 추출 결과와 마스킹된 글을 복사해 읽기를 끝낸다. 복사했으면 true.
     * 호출 기록의 provider는 COPY이고 input은 복사해 온 서류 버전이며 CLOVA 호출은 0이다.
     */
    private boolean copyIfAlreadyRead(AiJob job, long evidenceVersionId) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            EvidenceVersion version = versions.findById(evidenceVersionId).orElse(null);
            if (version == null) {
                skipJob(job, deletedReason(evidenceVersionId), job.getCallHistory());
                return true;
            }
            EvidenceVersion source = evidences.findFirstByEvidenceFile_Incident_IdAndSha256AndExtractionStatusAndIdNotOrderByIdAsc(
                    job.getIncidentId(), version.getSha256(), ExtractionStatus.DONE.name(), evidenceVersionId).orElse(null);
            if (source == null) {
                return false;
            }
            String history = JSON.writeValueAsString(List.of(new ReadCall(Instant.now().toString(), "COPY",
                    "evidence_version:" + source.getId(), 0)));
            finishRead(job, evidenceVersionId, source.getExtractedChunks(), source.getMaskedChunks(),
                    ChunkJson.maskedTexts(source.getMaskedChunks()), appendHistory(job.getCallHistory(), history),
                    labelStore.resultData(List.of()), copyMaskedCopy(job.getIncidentId(), source));
            return true;
        }));
    }

    static long evidenceVersionId(AiJob job) {
        return JSON.readTree(job.getRequestData()).path("evidenceVersionId").longValue();
    }

    private static String deletedReason(long evidenceVersionId) {
        return "입력 서류 버전이 지워짐: " + evidenceVersionId;
    }

    /** 결과 행 없이 DONE으로 끝낸다. 읽기, 분류, 사전 점검이 건너뛸 때 같이 쓴다. */
    private void skipJob(AiJob job, String reason, String callHistory) {
        log.info("{} 작업 {} 건너뜀: {}", job.getJobType(), job.getId(), reason);
        tx.executeWithoutResult(status -> jobs.findById(job.getId()).orElseThrow().complete(job.getMaskingStatus(), callHistory,
                JSON.writeValueAsString(Map.of("skipped", reason)), LocalDateTime.now()));
    }

    // 어떤 이유로 실패하든 서류를 FAILED로 바꿔, 추출 대기 서류가 남아 그 사건의 타임라인을 막지 않게 한다(직원-8).
    private void failRead(AiJob job, long evidenceVersionId, JobError error, String newHistory, Exception cause) {
        log.warn("서류 버전 {} 텍스트 추출 실패 {}", evidenceVersionId, error, cause);
        tx.executeWithoutResult(status -> {
            // 서류가 지워졌어도 작업은 끝나야 한다. 못 끝나면 RUNNING으로 남아 그 사건의 분석 생성을 막는다(isReadingEvidence).
            versions.findById(evidenceVersionId).ifPresent(v -> v.failExtraction("텍스트 추출 실패: " + error.reason()));
            jobs.findById(job.getId()).orElseThrow().fail(error, appendHistory(job.getCallHistory(), newHistory),
                    cause == null ? null : errorData(cause), LocalDateTime.now());
        });
        createAnalysisJobsIfReady(job.getIncidentId());
    }

    private record ReadCall(String at, String provider, String input, int calls) {
    }

    // 출력은 extracted_chunks에 있어서 넣지 않는다. OCR과 STT는 보낸 서류 번호만 기록한다(직원-10).
    private static String readHistory(long evidenceVersionId, ReadResult result) {
        return JSON.writeValueAsString(List.of(new ReadCall(Instant.now().toString(), result.reader(),
                "evidence_version:" + evidenceVersionId, result.ocrCalls())));
    }

    // ---- 분류: 기타 증빙(EVIDENCE) 서류 버전 하나의 종류를 제안한다 ----

    /** 서류 버전이 분류 대상이고 마스킹된 줄이 하나라도 있을 때만 만든다. 같은 key의 작업이 있으면 만들지 않는다. */
    static boolean needsClassify(String documentType, String classificationSource, List<String> maskedTexts) {
        return ClassifyService.isTarget(documentType, classificationSource) && maskedTexts.stream().anyMatch(Objects::nonNull);
    }

    private void createClassifyJob(long incidentId, EvidenceVersion version, List<String> maskedTexts) {
        EvidenceFile file = version.getEvidenceFile();
        if (!needsClassify(file.getDocumentType(), file.getClassificationSource(), maskedTexts)) {
            return;
        }
        String fingerprint = JobKeys.classifyFingerprint(ClassifyService.inputVersion(), version.getSha256());
        String key = JobKeys.classifyKey(version.getId(), fingerprint);
        if (jobs.existsByRequestKey(key)) {
            return;
        }
        String requestData = JSON.writeValueAsString(Map.of("evidenceVersionId", version.getId()));
        jobs.save(new AiJob(incidentId, JobType.CLASSIFY, fingerprint, key, requestData, Hashes.sha256(requestData)));
    }

    // ---- 사전 점검: 신청서와 확인원 서류 버전 하나가 올바른 서류인지 본다(피해-27) ----

    private void createPrecheckJob(long incidentId, EvidenceVersion version) {
        if (!UploadPrecheckService.isTarget(version)) {
            return;
        }
        String fingerprint = JobKeys.precheckFingerprint(UploadPrecheckService.inputVersion(), version.getSha256());
        String key = JobKeys.precheckKey(version.getId(), fingerprint);
        if (jobs.existsByRequestKey(key)) {
            return;
        }
        String requestData = JSON.writeValueAsString(Map.of("evidenceVersionId", version.getId()));
        jobs.save(new AiJob(incidentId, JobType.PRECHECK, fingerprint, key, requestData, Hashes.sha256(requestData)));
    }

    /** 점검에 넣는 서류. type은 돌기 직전의 종류이고 fragments는 마스킹된 글(분류에만 보낸다)이다. */
    private record PrecheckInput(DocumentType type, List<ReadLine> lines, List<EvidenceFragment> fragments, MaskingStatus maskingStatus) {
    }

    private void precheck(AiJob job) {
        long evidenceVersionId = evidenceVersionId(job);
        PrecheckInput input = tx.execute(status -> {
            EvidenceVersion version = versions.findById(evidenceVersionId).orElse(null);
            if (version == null) {
                return null;
            }
            List<String> texts = ChunkJson.maskedTexts(version.getMaskedChunks());
            List<FragmentRef> table = select(List.of(version)).table();
            return new PrecheckInput(DocumentType.valueOf(version.getEvidenceFile().getDocumentType()),
                    ChunkJson.extractedLines(version.getExtractedChunks()),
                    table.stream().map(ref -> new EvidenceFragment(ref.seq(), ClassifyService.DOCUMENT, null, null,
                            texts.get(ref.seq() - 1))).toList(),
                    texts.contains(null) ? MaskingStatus.PARTIAL : MaskingStatus.DONE);
        });
        if (input == null) {
            skipJob(job, deletedReason(evidenceVersionId), job.getCallHistory());
            return;
        }
        if (!UploadPrecheckService.isTarget(input.type().name())) {
            // 만든 뒤에 담당자가 종류를 고친 서류다. 점검할 종류가 아니라 결과 없이 끝낸다.
            skipJob(job, "서류 종류가 바뀜: " + input.type(), job.getCallHistory());
            return;
        }
        PrecheckAppInput app = PrecheckAppInput.of(knownReader.read(job.getIncidentId()),
                transactions.findSelectedOutgoing(job.getIncidentId()));
        var checked = prechecker.check(input.type(), input.lines(), input.fragments(), labelStore.labels(job.getIncidentId()), app);
        LlmFailure transientFailure = checked.transientFailure();
        if (transientFailure != null && retry.canRetry(job.getRetryCount())) {
            // 다른 LLM 작업(finishLlm)처럼 일시적 실패는 재시도 횟수까지 다시 돌리고, 다 쓰면 아래에서 점검 불가로 끝낸다.
            log.warn("{} 작업 {} LLM 일시적 실패, 다시 시도 {}회째 대기: {}", job.getJobType(), job.getId(),
                    job.getRetryCount() + 1, transientFailure.message());
            retryLater(job, JobError.LLM_ERROR, llmHistory(checked.calls()), errorData(transientFailure.message()));
            return;
        }
        tx.executeWithoutResult(status -> jobs.findById(job.getId()).orElseThrow().complete(input.maskingStatus(),
                appendHistory(job.getCallHistory(), llmHistory(checked.calls())), JSON.writeValueAsString(checked.verdict()),
                LocalDateTime.now()));
    }

    /** skippedReason이 있으면 LLM을 부르지 않는다. 없으면 fragments, table, maskingStatus가 LLM 입력이다. */
    private record ClassifyInput(String skippedReason, List<EvidenceFragment> fragments, List<FragmentRef> table,
            MaskingStatus maskingStatus) {
    }

    private ClassifyInput classifyInput(long evidenceVersionId) {
        EvidenceVersion version = versions.findById(evidenceVersionId).orElse(null);
        if (version == null) {
            return new ClassifyInput(deletedReason(evidenceVersionId), null, null, null);
        }
        EvidenceFile file = version.getEvidenceFile();
        if (!ClassifyService.isTarget(file.getDocumentType(), file.getClassificationSource())) {
            return new ClassifyInput("서류 종류가 이미 정해짐: " + file.getDocumentType() + ", " + file.getClassificationSource(),
                    null, null, null);
        }
        List<String> texts = ChunkJson.maskedTexts(version.getMaskedChunks());
        List<FragmentRef> table = select(List.of(version)).table();
        return new ClassifyInput(null,
                fragments(table, Map.of(evidenceVersionId, ClassifyService.DOCUMENT), Map.of(evidenceVersionId, texts)), table,
                texts.contains(null) ? MaskingStatus.PARTIAL : MaskingStatus.DONE);
    }

    private void classify(AiJob job) {
        long evidenceVersionId = evidenceVersionId(job);
        ClassifyInput input = tx.execute(status -> classifyInput(evidenceVersionId));
        if (input.skippedReason() != null) {
            skipJob(job, input.skippedReason(), job.getCallHistory());
            return;
        }
        var result = classifier.classify(input.fragments(), labelStore.labels(job.getIncidentId()));
        Outcome outcome = result.failure() != null ? Outcome.failed(result.failure(), result.calls())
                : Outcome.succeeded(result.calls(), AnalysisRows.classifyData(ClassifyService.PROMPT_VERSION,
                        model(result.calls()), evidenceVersionId, result, input.table()));
        finishLlm(job, outcome, input.table(), input.maskingStatus());
    }

    // ---- 분석: 사건의 마스킹된 서류들로 다섯 종류를 만든다 ----

    /**
     * 제출한 사건(DRAFT가 아님)에 추출 대기인 서류도 추출 작업도 없을 때, 서류 파일마다 최신 버전 중 추출이 끝나고 마스킹된 줄이 하나라도 있는 것으로
     * 분석 작업 다섯을 만든다. 담당자 분석은 제출 시점의 서류만 쓰므로 작성 중(DRAFT)인 사건에는 만들지 않는다(서류 읽기, 분류, 사전 점검은 DRAFT에서도 돈다).
     * 넣을 것이 없거나 같은 fingerprint의 작업이 이미 있으면 그 작업은 만들지 않는다.
     */
    private void createAnalysisJobsIfReady(long incidentId) {
        createAnalysisJobsIfReady(incidentId, JobType.ANALYSIS_TYPES);
    }

    /** types만 만든다. 서류를 다시 읽은 뒤에는 전부(새 서류 묶음이라 key가 다르다), 이미 분석한 사건을 채울 때는 없는 종류만 넘긴다. */
    private void createAnalysisJobsIfReady(long incidentId, List<JobType> types) {
        tx.executeWithoutResult(status -> {
            if (incidents.findById(incidentId).orElseThrow().isDraft() || isReadingEvidence(incidentId)) {
                return;
            }
            EvidenceSelection selection = analysisSelection(evidences.findLatestVersions(incidentId));
            if (selection.table().isEmpty()) {
                return;
            }
            String requestData = AnalysisRows.requestData(selection.evidenceVersionIds(), selection.table());
            for (JobType type : types) {
                String fingerprint = analysisFingerprint(type, inputVersion(type), selection);
                String key = JobKeys.analysisKey(type, incidentId, fingerprint);
                if (!jobs.existsByRequestKey(key)) {
                    jobs.save(new AiJob(incidentId, type, fingerprint, key, requestData, Hashes.sha256(requestData)));
                }
            }
        });
    }

    /** 서류를 다 읽은 뒤 제출한 사건은 READ가 끝나는 계기가 없고 새 종류는 이미 분석한 사건에도 필요해서, 작업이 없는 분석 종류가 있는 사건을 찾아 그 종류만 만든다. */
    private void createAnalysisJobsForSubmitted() {
        List<Long> incidentIds = tx.execute(status -> evidences.findIncidentsMissingAnalysisJobType(
                ExtractionStatus.DONE.name(), JobType.ANALYSIS_TYPES, JobType.ANALYSIS_TYPES.size()));
        for (long incidentId : incidentIds) {
            List<JobType> existing = tx.execute(status -> jobs.findAllByIncidentIdAndJobTypeIn(incidentId, JobType.ANALYSIS_TYPES))
                    .stream().map(AiJob::getJobType).toList();
            createAnalysisJobsIfReady(incidentId, missingAnalysisTypes(existing));
        }
    }

    /** 이미 작업이 있는 종류(상태와 key가 무엇이든)를 뺀 분석 종류 */
    static List<JobType> missingAnalysisTypes(Collection<JobType> existing) {
        return JobType.ANALYSIS_TYPES.stream().filter(type -> !existing.contains(type)).toList();
    }

    /** 텍스트를 읽는 중이거나 읽을 차례인 서류가 있는지. 자동 분석과 담당자의 사건 전체 재분석 요청이 같이 쓴다. */
    private boolean isReadingEvidence(long incidentId) {
        return evidences.existsByEvidenceFile_Incident_IdAndExtractionStatusAndMimeTypeIn(
                incidentId, ExtractionStatus.PENDING.name(), READABLE_MIME_TYPES)
                || jobs.existsByIncidentIdAndJobTypeAndStatusIn(incidentId, JobType.READ,
                        List.of(JobStatus.QUEUED, JobStatus.RUNNING));
    }

    /**
     * 정렬 규칙 버전. 서류 종류 순서(DocumentType 선언 순서)나 같은 종류 안의 순서를 바꾸면 올려서 request_key가 갈리게 한다.
     */
    static final String ORDER_VERSION = "order-v1";

    /**
     * 분석 작업에 넣을 서류 버전 번호, 서류 종류와 파일 sha256(documentKeys, request_key의 재료), 근거로 댈 수 있는 줄 표.
     * 셋 모두 select가 정한 같은 순서다.
     */
    record EvidenceSelection(List<Long> evidenceVersionIds, List<String> documentKeys, List<FragmentRef> table) {
    }

    private String analysisFingerprint(JobType type, String inputVersion, EvidenceSelection selection) {
        return JobKeys.analysisFingerprint(type, inputVersion, llm.model(), ORDER_VERSION, selection.documentKeys());
    }

    /**
     * 추출이 끝나고(DONE) 마스킹된 줄이 하나라도 있는 서류 버전만 골라 담는다. 자동 분석과 담당자 요청(CASE, EVIDENCE)이 같이 쓴다.
     * 순서는 서류 종류(DocumentType 선언 순서), 같은 종류 안은 파일 sha256 순이다. 업로드 순서(서류 버전 번호)에 기대지 않아서
     * 같은 서류 묶음은 항상 같은 LLM 입력, 근거 번호, request_key가 된다. 종류가 목록에 없으면 순서를 정할 수 없어 예외로 드러낸다.
     */
    static EvidenceSelection select(Collection<EvidenceVersion> candidates) {
        List<EvidenceVersion> sorted = candidates.stream()
                .sorted(Comparator.comparingInt((EvidenceVersion v) -> documentType(v).ordinal()).thenComparing(EvidenceVersion::getSha256))
                .toList();
        List<Long> evidenceVersionIds = new ArrayList<>();
        List<String> documentKeys = new ArrayList<>();
        List<FragmentRef> table = new ArrayList<>();
        for (EvidenceVersion version : sorted) {
            if (!ExtractionStatus.DONE.name().equals(version.getExtractionStatus())) {
                continue;
            }
            List<String> texts = ChunkJson.maskedTexts(version.getMaskedChunks());
            int before = table.size();
            for (int i = 0; i < texts.size(); i++) {
                if (texts.get(i) != null) {
                    table.add(new FragmentRef(version.getId(), i + 1));
                }
            }
            if (table.size() > before) {
                evidenceVersionIds.add(version.getId());
                documentKeys.add(documentType(version).name() + ":" + version.getSha256());
            }
        }
        return new EvidenceSelection(evidenceVersionIds, documentKeys, table);
    }

    /**
     * 분석 다섯 종류(타임라인, 요약, 서류 점검, 태깅, 사건 분류)에 넣을 서류 버전. select에서 신분증을 뺀다. 신분증 글에는 분석에 쓸 사건 내용이 없고
     * 주민번호 같은 고유식별정보가 몰려 있어, 마스킹이 OCR 오인식을 놓치면 그대로 LLM으로 나간다. 신분증 확인은 사전 점검이 코드로 한다.
     */
    static EvidenceSelection analysisSelection(Collection<EvidenceVersion> candidates) {
        return select(candidates.stream().filter(v -> !isIdCard(v)).toList());
    }

    private static boolean isIdCard(EvidenceVersion version) {
        return documentType(version) == DocumentType.ID_CARD;
    }

    private static DocumentType documentType(EvidenceVersion version) {
        String name = version.getEvidenceFile().getDocumentType();
        return DocumentType.find(name).orElseThrow(() -> new IllegalStateException(
                "서류 종류 목록에 없는 값이라 분석 순서를 정할 수 없음: " + name + " (서류 버전 " + version.getId() + ")"));
    }

    // fingerprint에 넣는 버전. 태깅은 입력 앞에 붙는 점검 항목 목록도 넣어, 목록의 코드나 이름이 바뀌면 태깅만 다시 돈다.
    private static String inputVersion(JobType type) {
        return switch (type) {
            case TIMELINE -> TimelineService.PROMPT_VERSION;
            case SUMMARY -> SummaryService.PROMPT_VERSION;
            case DOC_CHECK -> DocCheckService.PROMPT_VERSION;
            case TAGGING -> TaggingService.PROMPT_VERSION + "\n" + TaggingService.itemList(CheckItems.TAG_TARGETS);
            case FRAUD_TYPE -> FraudTypeService.PROMPT_VERSION;
            case READ, CLASSIFY, PRECHECK, SIMILAR -> throw new IllegalArgumentException("분석 작업이 아님: " + type);
        };
    }

    /**
     * LLM에 보낼 입력. 번호 1..N은 이 호출에서만 쓰고(request_data의 fragments 순서), maskedTexts가 null인 줄은 table에 없다.
     * versionIdByDocument는 LLM에 보낸 서류 이름 -> 서류 버전 번호로, 서류 점검 결과를 서류 버전에 붙일 때 쓴다.
     */
    record AnalysisInput(List<EvidenceFragment> fragments, int caseYear, MaskingStatus maskingStatus,
            Map<String, Long> versionIdByDocument) {
    }

    // 제출한 뒤에는 서류를 지울 수 없어 분석 입력 서류 버전은 지워지지 않는다(c4bc52a: DRAFT는 분석하지 않고 삭제는 DRAFT에서만). 그래서 없을 때를 따로 처리하지 않는다.
    private AnalysisInput analysisInput(AiJob job, List<Long> evidenceVersionIds, List<FragmentRef> table) {
        Map<Long, EvidenceVersion> byId = new LinkedHashMap<>();
        versions.findAllById(evidenceVersionIds).forEach(v -> byId.put(v.getId(), v));
        int caseYear = incidents.findById(job.getIncidentId()).orElseThrow().getCreatedAt().getYear();
        return analysisInput(evidenceVersionIds.stream().map(byId::get).toList(), table, caseYear);
    }

    /** selected는 select가 정한 순서(evidenceVersionIds)의 서류 버전이다. 서류 이름의 번호와 fragment 번호가 이 순서를 따른다. */
    static AnalysisInput analysisInput(List<EvidenceVersion> selected, List<FragmentRef> table, int caseYear) {
        // 서류 이름은 서류 종류로 만든다. 파일 이름(original_name)에는 실명이 들어 있을 수 있어 LLM에 보내지 않는다.
        List<String> names = AnalysisRows.documentNames(selected.stream().map(v -> v.getEvidenceFile().getDocumentType()).toList());
        Map<Long, String> nameById = new LinkedHashMap<>();
        Map<String, Long> versionIdByDocument = new LinkedHashMap<>();
        Map<Long, List<String>> textsById = new LinkedHashMap<>();
        boolean dropped = false;
        for (int i = 0; i < selected.size(); i++) {
            EvidenceVersion version = selected.get(i);
            long id = version.getId();
            nameById.put(id, names.get(i));
            versionIdByDocument.put(names.get(i), id);
            List<String> texts = ChunkJson.maskedTexts(version.getMaskedChunks());
            textsById.put(id, texts);
            dropped |= texts.contains(null);
        }
        return new AnalysisInput(fragments(table, nameById, textsById), caseYear,
                dropped ? MaskingStatus.PARTIAL : MaskingStatus.DONE, versionIdByDocument);
    }

    /** LLM에 보낼 fragment. 번호는 table 순서대로 1..N이라 응답의 번호를 table[번호 - 1]로 되돌린다(AnalysisRows). */
    private static List<EvidenceFragment> fragments(List<FragmentRef> table, Map<Long, String> nameById,
            Map<Long, List<String>> textsById) {
        List<EvidenceFragment> fragments = new ArrayList<>();
        for (int i = 0; i < table.size(); i++) {
            FragmentRef ref = table.get(i);
            fragments.add(new EvidenceFragment(i + 1, nameById.get(ref.evidenceVersionId()), null, null,
                    textsById.get(ref.evidenceVersionId()).get(ref.seq() - 1)));
        }
        return fragments;
    }

    /**
     * 종류마다 다른 결과 dto에서 실패 처리와 저장이 한 벌로 쓰는 것만 모은 것이다. 실패하면 failure가 있고 analysisData는 null,
     * 성공하면 failure가 null이고 analysisData(ai_analysis_versions.analysis_data)와 타임라인 항목(TIMELINE만, 나머지는 빈 목록)이 있다.
     */
    private record Outcome(LlmFailure failure, List<LlmCall> calls, String analysisData,
            List<com.withwon.integration.ai.dto.TimelineEvent> events) {

        static Outcome failed(LlmFailure failure, List<LlmCall> calls) {
            return new Outcome(failure, calls, null, List.of());
        }

        static Outcome succeeded(List<LlmCall> calls, String analysisData) {
            return new Outcome(null, calls, analysisData, List.of());
        }
    }

    private static String model(List<LlmCall> calls) {
        return calls.getLast().model();
    }

    private Outcome analyze(JobType type, AnalysisInput input, List<Long> ids, List<FragmentRef> table,
            List<MaskLabel> labels, String maskedInstruction) {
        switch (type) {
            case TIMELINE -> {
                var r = timeline.build(input.fragments(), labels, input.caseYear(), maskedInstruction);
                return r.failure() != null ? Outcome.failed(r.failure(), r.calls())
                        : new Outcome(null, r.calls(),
                                AnalysisRows.timelineData(TimelineService.PROMPT_VERSION, model(r.calls()), ids), r.events());
            }
            case SUMMARY -> {
                var r = summary.summarize(input.fragments(), labels, maskedInstruction);
                return r.failure() != null ? Outcome.failed(r.failure(), r.calls())
                        : Outcome.succeeded(r.calls(), AnalysisRows.summaryData(SummaryService.PROMPT_VERSION,
                                model(r.calls()), ids, r, table));
            }
            case DOC_CHECK -> {
                var r = docCheck.check(input.fragments(), labels);
                return r.failure() != null ? Outcome.failed(r.failure(), r.calls())
                        : Outcome.succeeded(r.calls(), AnalysisRows.docCheckData(DocCheckService.PROMPT_VERSION,
                                model(r.calls()), ids, r, table, input.versionIdByDocument()));
            }
            case TAGGING -> {
                var r = tagging.tag(CheckItems.TAG_TARGETS, input.fragments(), labels);
                return r.failure() != null ? Outcome.failed(r.failure(), r.calls())
                        : Outcome.succeeded(r.calls(), AnalysisRows.taggingData(TaggingService.PROMPT_VERSION,
                                model(r.calls()), ids, CheckItems.TAG_TARGETS, r, table));
            }
            case FRAUD_TYPE -> {
                var r = fraudType.classify(input.fragments(), labels);
                return r.failure() != null ? Outcome.failed(r.failure(), r.calls())
                        : Outcome.succeeded(r.calls(), AnalysisRows.fraudTypeData(FraudTypeService.PROMPT_VERSION,
                                model(r.calls()), ids, r, table));
            }
            default -> throw new IllegalArgumentException("분석 작업이 아님: " + type);
        }
    }

    private void runAnalysis(AiJob job) {
        List<Long> evidenceVersionIds = AnalysisRows.evidenceVersionIds(job.getRequestData());
        List<FragmentRef> table = AnalysisRows.fragmentTable(job.getRequestData());
        AnalysisInput input = tx.execute(status -> analysisInput(job, evidenceVersionIds, table));
        List<MaskLabel> labels = labelStore.labels(job.getIncidentId());

        String instruction = AnalysisRows.instruction(job.getRequestData());
        String maskedInstruction = null;
        if (instruction != null) {
            if (!JobType.REANALYSIS_TYPES.contains(job.getJobType())) {
                throw new IllegalStateException(job.getJobType() + " 작업에는 요청문이 있을 수 없음: " + job.getId());
            }
            maskedInstruction = masker.maskInstruction(instruction, knownReader.read(job.getIncidentId()), labels);
            if (maskedInstruction == null) {
                // 같은 글은 다시 해도 같은 결과라 일시적 실패로 다루지 않는다. 요청문 내용은 로그에 남기지 않는다.
                log.warn("{} 작업 {} 요청문 마스킹 실패, AI에 보내지 않음", job.getJobType(), job.getId());
                failJob(job, JobError.MASK_FAILED, null, null);
                return;
            }
        }

        Outcome outcome = analyze(job.getJobType(), input, evidenceVersionIds, table, labels, maskedInstruction);
        finishLlm(job, outcome, table, input.maskingStatus());
    }

    // ---- 비슷한 사례 고르기: 요청한 시점의 후보(request_data)를 저장된 결과로 다시 읽어 LLM에 글만 보낸다 ----

    private record SimilarSubject(SimilarCaseService.Subject subject, int masked, int failed) {
    }

    private void similar(AiJob job) {
        SimilarInputs inputs = AnalysisRows.similarInputs(job.getRequestData());
        List<SimilarSubject> subjects = new ArrayList<>();
        subjects.add(similarSubject(inputs.current(), inputs.currentItemCodes(), null));
        for (SimilarInput candidate : inputs.candidates()) {
            SimilarCaseFinder.DecidedCase decided = similarFinder.decidedOf(candidate.decisionId());
            subjects.add(similarSubject(candidate, decided.itemCodes().stream().sorted().toList(), decided.decision()));
        }
        for (int i = 0; i < subjects.size(); i++) {
            if (subjects.get(i).masked() == 0) {
                // 보낼 문장이 하나도 없으면 비교할 수 없다. 같은 글은 다시 해도 같아서 다시 시도하지 않는다.
                log.warn("SIMILAR 작업 {} {}번째 사건의 요약 문장 {}개 중 보낼 수 있는 것이 없어 AI에 보내지 않음", job.getId(), i,
                        subjects.get(i).failed());
                failJob(job, JobError.SIMILAR_MASK_FAILED, null, null);
                return;
            }
            if (subjects.get(i).failed() > 0) {
                log.warn("SIMILAR 작업 {} {}번째 사건의 요약 문장 {}개를 번호 마스킹하지 못해 보내지 않음", job.getId(), i, subjects.get(i).failed());
            }
        }
        SimilarResult result = similar.compare(subjects.getFirst().subject(),
                subjects.stream().skip(1).map(SimilarSubject::subject).toList());
        Outcome outcome = result.failure() != null ? Outcome.failed(result.failure(), result.calls())
                : Outcome.succeeded(result.calls(), AnalysisRows.similarData(SimilarCaseService.PROMPT_VERSION,
                        model(result.calls()), inputs, result));
        finishLlm(job, outcome, List.of(), MaskingStatus.DONE);
    }

    /**
     * 사건 하나의 LLM 입력. 요약 문장은 번호 마스킹(MaskService.maskSummary)만 한 번 더 한다. decision은 후보의 결정이고 현재 사건은 null이다.
     */
    private SimilarSubject similarSubject(SimilarInput input, List<String> itemCodes, CaseDecision decision) {
        List<String> texts = tx.execute(status -> AnalysisRows.summaryTexts(
                analyses.findById(input.summaryVersionId()).orElseThrow().getAnalysisData()));
        List<String> tagNames = tx.execute(status -> AnalysisRows.tagCodes(
                analyses.findById(input.taggingVersionId()).orElseThrow().getAnalysisData())).stream()
                .sorted().map(CheckItems::nameOf).toList();
        String fraudType = input.fraudTypeVersionId() == null ? null : tx.execute(status -> AnalysisRows.fraudType(
                analyses.findById(input.fraudTypeVersionId()).orElseThrow().getAnalysisData()).fraudType().label());
        List<String> masked = masker.maskSummary(texts);
        int failed = (int) masked.stream().filter(Objects::isNull).count();
        return new SimilarSubject(new SimilarCaseService.Subject(fraudType, tagNames, itemCodes.stream().map(CheckItems::nameOf).toList(),
                decision, masked), masked.size() - failed, failed);
    }

    /**
     * LLM 작업의 끝맺음(분석 다섯과 분류가 같이 쓴다). 실패면 JobError로 바꿔 다시 대기하거나 실패로 끝내고, 성공이면 결과 행(과 타임라인 항목)을 저장하고 작업을 끝낸다.
     */
    private void finishLlm(AiJob job, Outcome outcome, List<FragmentRef> table, MaskingStatus maskingStatus) {
        String history = llmHistory(outcome.calls());
        LlmFailure failure = outcome.failure();
        if (failure != null) {
            // 결과가 JobError를 직접 담으면 결과 dto가 ai_jobs 저장 코드를 알게 되어 여기서 매핑한다.
            JobError error = switch (failure.kind()) {
                case FORMAT -> JobError.LLM_FORMAT;
                case REFUSED -> JobError.LLM_REFUSED;
                case CALL_ERROR -> JobError.LLM_ERROR;
            };
            if (failure.retryable() && retry.canRetry(job.getRetryCount())) {
                log.warn("{} 작업 {} LLM 일시적 실패, 다시 시도 {}회째 대기: {}", job.getJobType(), job.getId(),
                        job.getRetryCount() + 1, failure.message());
                retryLater(job, error, history, errorData(failure.message()));
            } else {
                failJob(job, error, history, errorData(failure.message()));
            }
            return;
        }

        tx.executeWithoutResult(status -> {
            Incident incident = incidents.findById(job.getIncidentId()).orElseThrow();
            AiAnalysisVersion analysis = analyses.save(new AiAnalysisVersion(job.getIncidentId(), job.getId(),
                    analyses.maxVersionNo(job.getIncidentId()) + 1, incident.getVersion(), outcome.analysisData()));
            // timeline_events에 정렬 컬럼이 없어 TimelineService가 정렬한 순서대로 넣고 id 순으로 읽는다.
            for (var event : outcome.events()) {
                timelineEvents.save(new TimelineEvent(job.getIncidentId(), analysis.getId(),
                        AnalysisRows.occurredAt(event.date(), event.time()),
                        AnalysisRows.precision(event.date(), event.time()), event.displayWhat(),
                        AnalysisRows.evidenceData(event, table)));
            }
            jobs.findById(job.getId()).orElseThrow().complete(maskingStatus,
                    appendHistory(job.getCallHistory(), history), null, LocalDateTime.now());
        });
    }

    private record LlmHistoryItem(String at, String provider, String model, String promptVersion, String input,
            String output) {
    }

    // LLM은 마스킹된 입력과 응답 원문을 기록한다(직원-10). 실패한 작업에도 남긴다.
    private static String llmHistory(List<LlmCall> calls) {
        return JSON.writeValueAsString(calls.stream().map(c -> new LlmHistoryItem(c.at().toString(), c.provider(),
                c.model(), c.promptVersion(), c.input(), c.output())).toList());
    }

    // ---- 실패 저장 ----

    private void failJob(AiJob job, JobError errorCode, String newHistory, String resultData) {
        tx.executeWithoutResult(status -> jobs.findById(job.getId()).orElseThrow()
                .fail(errorCode, appendHistory(job.getCallHistory(), newHistory), resultData, LocalDateTime.now()));
    }

    private void retryLater(AiJob job, JobError errorCode, String newHistory, String resultData) {
        tx.executeWithoutResult(status -> jobs.findById(job.getId()).orElseThrow()
                .retryLater(errorCode, appendHistory(job.getCallHistory(), newHistory), resultData, LocalDateTime.now()));
    }

    // 앞 시도의 기록이 어떤 경로로도 지워지지 않게 이어 붙인다. 이번 시도에 새 기록이 없으면 앞 기록을 그대로 둔다.
    private static String appendHistory(String previous, String added) {
        if (previous == null) {
            return added;
        }
        if (added == null) {
            return previous;
        }
        List<JsonNode> merged = new ArrayList<>(JSON.readTree(previous).valueStream().toList());
        merged.addAll(JSON.readTree(added).valueStream().toList());
        return JSON.writeValueAsString(merged);
    }

    private static String errorData(Exception e) {
        return errorData(e.getClass().getSimpleName() + ": " + e.getMessage());
    }

    private static String errorData(String message) {
        return JSON.writeValueAsString(Map.of("error", message == null ? "" : message));
    }
}
