package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.bank.BankSecurityEventRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.FraudMethod;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.domain.timeline.VisibleTimeline;
import com.withwon.employee.compensation.service.AccessRecords;
import com.withwon.employee.compensation.service.CompJudgeService.AccessRecord;
import com.withwon.integration.ai.dto.ClassifySuggestion;
import com.withwon.integration.ai.dto.DocumentCheck;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import com.withwon.integration.ai.dto.IncidentAnalysis.Change;
import com.withwon.integration.ai.dto.IncidentAnalysis.Job;
import com.withwon.integration.ai.dto.IncidentAnalysis.Version;
import com.withwon.integration.ai.dto.StoredSimilarPick;
import com.withwon.integration.ai.dto.SummaryCheck;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사건의 분석 결과 조회(직원-8, 명세 EMP-05)와 변경안 판정(직원-23). 작업 목록, 타임라인과 요약 결과 버전 목록, 보여 줄 요약과 타임라인 항목, 대기 중인 변경안을 준다.
 * ai_jobs 해석(request_key, 작업 종류)이 AI 패키지가 아는 규칙이라 AiJobService와 따로 여기 둔다.
 *
 * <p>같은 종류의 결과가 여러 개일 때 보여 주는 것은 "반영된 버전"이다. 직원이 확정한 값은 승인 없이 바뀌지 않아야 해서(직원-23) 최신 성공 결과가 아니다.
 * review_status가 APPROVED인 버전 중 작업 id가 가장 큰 것이 반영된 버전이고, 승인한 것이 없으면 성공한 첫 버전(작업 id가 가장 작은 것)이 자동으로 반영된다
 * (아직 직원이 확정한 값이 없으니까). 그 뒤 생긴 PENDING 버전은 재분석이든 서류 추가 뒤 자동 분석이든 승인해야 반영된다. 이것이 대기 중인 변경안이다.
 *
 * <p>최신, 첫 버전은 version_no가 아니라 작업 id로 고른다. 일시적 실패로 다시 대기가 된 옛 작업이 그 사이 생긴 새 작업보다 늦게 끝나면 version_no가 더 커지는데,
 * 작업 id는 만든 순서이고 곧 입력 서류 묶음의 순서이기 때문이다. analysis_data.type으로 찾지 않는다(JSON 네이티브 쿼리에 인덱스가 없고,
 * 작업 상태는 어차피 ai_jobs에서 읽는다).
 *
 * <p>최신 작업이 FAILED, QUEUED, RUNNING이어도 반영된 결과를 같이 준다. AI 실패가 심사 중단으로 이어지면 안 되기 때문이다(직원-8).
 * 그 결과는 최신 자료로 만든 것이 아니라서 outdated로 표시한다.
 *
 * <p>사건 분류(FRAUD_TYPE)는 서류 점검처럼 반영된 버전 규칙 없이 결과 행이 있는 가장 최근 작업의 결과를 준다(승인 대상이 아니다).
 * 수단은 가장 최근 태깅 결과의 태그에서 근거가 있는 항목을 {@link FraudMethod}로 바꾼 것이고,
 * 이 사건 거래 중 접속 기록이 원격이나 새 기기인 것이 있으면 원격 이체가 붙는다(접속 기록은 태깅이 아니라 보안 이벤트에 있다).
 *
 * <p>태깅(TAGGING) 결과는 명세상 EMP-28 몫이라 여기서 주지 않는다(DB에는 저장한다). 서류 점검(DOC_CHECK) 결과는 EMP-11이 {@link #docChecks}로 받는다.
 * 서류 점검은 참고용 요약이고 보완 여부는 사람이 보완 요청(직원-30)에서 정하며 승인(EMP-09)은 타임라인과 요약만 받으므로,
 * 반영된 버전 규칙 없이 결과 행이 있는 가장 최근 작업의 결과를 준다.
 * 서류 분류(CLASSIFY)는 서류 버전마다 하나라 작업은 서류별 READ처럼 jobs에 넣고(재시도가 보이게), 결과는 반영된 버전 규칙 없이
 * 서류 버전마다 가장 최근 성공 결과를 {@link #classifications}로 준다(EMP-11). 결과 행이 PENDING으로 남아도 변경안(AI_CHANGE)이 아니다.
 */
@Service
public class AnalysisQueryService {

    /** 이 API가 결과(versions, summary, events)를 주는 작업 종류. 변경안 검토(직원-23)의 대상 종류이기도 하다. */
    public static final List<JobType> RESULT_TYPES = List.of(JobType.TIMELINE, JobType.SUMMARY);

    /** 반영된 버전(결과가 없으면 null)과 그보다 뒤에 생겨 승인을 기다리는 변경안(작업 id 오름차순) */
    public record Reflection(AiAnalysisVersion applied, List<Change> pending) {
    }

    /** 이 사건의 TIMELINE이나 SUMMARY 결과 버전과 그 종류 */
    public record ResultVersion(AiAnalysisVersion version, JobType type) {
    }

    private final AiJobRepository jobs;
    private final AiAnalysisVersionRepository analyses;
    private final TimelineEventRepository timelineEvents;
    private final AiEvidenceRepository evidences;
    private final IncidentTransactionRepository incidentTransactions;
    private final BankSecurityEventRepository securityEvents;

    public AnalysisQueryService(AiJobRepository jobs, AiAnalysisVersionRepository analyses,
            TimelineEventRepository timelineEvents, AiEvidenceRepository evidences,
            IncidentTransactionRepository incidentTransactions, BankSecurityEventRepository securityEvents) {
        this.jobs = jobs;
        this.analyses = analyses;
        this.timelineEvents = timelineEvents;
        this.evidences = evidences;
        this.incidentTransactions = incidentTransactions;
        this.securityEvents = securityEvents;
    }

    /**
     * versionId가 있으면 그 결과 버전을 보여 준다(TIMELINE이면 events, SUMMARY이면 summary가 그 버전이고 다른 쪽은 반영된 결과).
     * 없는 행, 다른 사건의 행, TIMELINE이나 SUMMARY가 아닌 작업의 행은 모두 이 사건의 TIMELINE, SUMMARY 작업 목록에 없어 404다.
     */
    @Transactional(readOnly = true)
    public IncidentAnalysis find(long incidentId, Long versionId) {
        Map<JobType, List<AiJob>> byType = jobs.findAllByIncidentIdAndJobTypeIn(incidentId, JobType.ANALYSIS_TYPES)
                .stream().collect(Collectors.groupingBy(AiJob::getJobType));
        Map<JobType, AiJob> latest = new EnumMap<>(JobType.class);
        List<Job> jobList = new ArrayList<>();
        // 다섯 종류를 다 준다. 실패한 서류 점검, 태깅 작업도 재시도하려면 화면이 jobId를 알아야 하는데 아직 그 결과를 내려주는 API가 없다.
        for (JobType type : JobType.ANALYSIS_TYPES) {
            AiJob job = latest(byType.getOrDefault(type, List.of()));
            latest.put(type, job);
            if (job != null) {
                jobList.add(new Job(job, null));
            }
        }
        jobList.addAll(reads(incidentId));
        jobList.addAll(classifies(incidentId));

        Map<Long, AiJob> resultJobs = RESULT_TYPES.stream().flatMap(t -> byType.getOrDefault(t, List.of()).stream())
                .collect(Collectors.toMap(AiJob::getId, Function.identity()));
        List<AiAnalysisVersion> rows = analyses.findAllByAiJobIdIn(resultJobs.keySet());
        Map<JobType, Reflection> reflections = new EnumMap<>(JobType.class);
        for (JobType type : RESULT_TYPES) {
            List<AiJob> typeJobs = byType.getOrDefault(type, List.of());
            Set<Long> typeJobIds = typeJobs.stream().map(AiJob::getId).collect(Collectors.toSet());
            reflections.put(type, reflection(typeJobs, rows.stream().filter(r -> typeJobIds.contains(r.getAiJobId())).toList()));
        }

        List<Version> versions = rows.stream()
                .sorted(Comparator.comparing(AiAnalysisVersion::getAiJobId).reversed())
                .map(row -> version(resultJobs.get(row.getAiJobId()), row, latest)).toList();

        AiAnalysisVersion chosen = versionId == null ? null : rows.stream().filter(r -> r.getId().equals(versionId))
                .findFirst().orElseThrow(() -> new AnalysisVersionNotFoundException(versionId));
        JobType chosenType = chosen == null ? null : resultJobs.get(chosen.getAiJobId()).getJobType();

        AiAnalysisVersion summaryRow = chosenType == JobType.SUMMARY ? chosen : reflections.get(JobType.SUMMARY).applied();
        AiAnalysisVersion timelineRow = chosenType == JobType.TIMELINE ? chosen : reflections.get(JobType.TIMELINE).applied();
        Version summary = summaryRow == null ? null : version(resultJobs.get(summaryRow.getAiJobId()), summaryRow, latest);
        // 보여 줄 타임라인 결과가 없어도 담당자가 사건 단위로 더한 항목은 있다.
        List<VisibleTimeline.Visible> events = VisibleTimeline.of(
                timelineEvents.findShownRows(timelineRow == null ? null : timelineRow.getId(), incidentId));
        List<Change> changes = reflections.values().stream().flatMap(r -> r.pending().stream())
                .sorted(Comparator.comparing((Change c) -> c.job().getId()).reversed()).toList();
        return new IncidentAnalysis(jobList, versions, summary, events, changes, fraudResult(incidentId, byType));
    }

    /**
     * 수법은 성공한 가장 최근 사건 분류 결과, 수단은 성공한 가장 최근 태깅 결과(근거가 있는 태그만)와 이 사건 거래의 접속 기록이다.
     * 사건 분류 결과가 없으면 null이고 보안 이벤트도 읽지 않는다.
     */
    private IncidentAnalysis.FraudResult fraudResult(long incidentId, Map<JobType, List<AiJob>> byType) {
        Optional<Picked> fraud = pickNewest(byType.getOrDefault(JobType.FRAUD_TYPE, List.of()));
        if (fraud.isEmpty()) {
            return null;
        }
        Set<String> codes = pickNewest(byType.getOrDefault(JobType.TAGGING, List.of()))
                .map(tagging -> AnalysisRows.tagCodes(tagging.row().getAnalysisData())).orElse(Set.of());
        List<FraudMethod> methods = FraudMethod.of(codes, remoteAccess(incidentId));
        return new IncidentAnalysis.FraudResult(AnalysisRows.fraudType(fraud.get().row().getAnalysisData()), methods,
                !fraud.get().latestJob());
    }

    /** 이 사건 거래 중 접속 기록이 원격이나 새 기기인 것이 있는가. 다른 사건 거래의 기록이 섞이지 않게 사건 거래 id로 거른다. */
    private boolean remoteAccess(long incidentId) {
        List<IncidentTransaction> incidentTxs = incidentTransactions.findAllByIncident_IdOrderByIdAsc(incidentId);
        if (incidentTxs.isEmpty()) {
            return false;
        }
        Set<Long> transactionIds = incidentTxs.stream().map(t -> t.getTransaction().getId()).collect(Collectors.toSet());
        Long customerId = incidentTxs.getFirst().getIncident().getCustomer().getId();
        return AccessRecords.byTransaction(securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(customerId)).entrySet().stream()
                .anyMatch(e -> transactionIds.contains(e.getKey()) && e.getValue() == AccessRecord.REMOTE_OR_NEW_DEVICE);
    }

    /** 이 사건의 TIMELINE이나 SUMMARY 결과 버전 하나. 없는 행, 다른 사건의 행, 다른 종류의 행은 404다. */
    @Transactional(readOnly = true)
    public ResultVersion resultVersion(long incidentId, long versionId) {
        AiAnalysisVersion row = analyses.findById(versionId).filter(r -> r.getIncidentId().equals(incidentId))
                .orElseThrow(() -> new AnalysisVersionNotFoundException(versionId));
        JobType type = jobs.findById(row.getAiJobId())
                .orElseThrow(() -> new IllegalStateException("분석 결과 " + versionId + "의 AI 작업이 없음")).getJobType();
        if (!RESULT_TYPES.contains(type)) {
            throw new AnalysisVersionNotFoundException(versionId);
        }
        return new ResultVersion(row, type);
    }

    /** 사건의 type 결과 중 반영된 버전과 대기 중인 변경안 */
    @Transactional(readOnly = true)
    public Reflection reflection(long incidentId, JobType type) {
        List<AiJob> typeJobs = jobs.findAllByIncidentIdAndJobTypeIn(incidentId, List.of(type));
        return reflection(typeJobs, analyses.findAllByAiJobIdIn(typeJobs.stream().map(AiJob::getId).toList()));
    }

    /** AI 고르기(SIMILAR) 결과의 고른 사례들 */
    public List<StoredSimilarPick> similarPicks(AiAnalysisVersion similar) {
        return AnalysisRows.similarPicks(similar.getAnalysisData());
    }

    /** 요약 결과의 확인 필요 항목(checks[]). 인덱스가 불일치 id의 뒷부분이다. */
    public List<SummaryCheck> checks(AiAnalysisVersion summary) {
        return AnalysisRows.checks(summary.getAnalysisData());
    }

    private static Version version(AiJob job, AiAnalysisVersion row, Map<JobType, AiJob> latest) {
        return new Version(job, row, !job.getId().equals(latest.get(job.getJobType()).getId()));
    }

    /** 서류 파일마다 최신 버전의 READ 작업. READ 작업이 없는 버전(다른 형식, 아직 만들지 않은 것)은 뺀다. */
    private List<Job> reads(long incidentId) {
        List<EvidenceVersion> latest = evidences.findLatestVersions(incidentId);
        Map<String, AiJob> byKey = jobs.findAllByRequestKeyIn(latest.stream().map(v -> JobKeys.readKey(v.getId())).toList())
                .stream().collect(Collectors.toMap(AiJob::getRequestKey, Function.identity()));
        return latest.stream().filter(v -> byKey.containsKey(JobKeys.readKey(v.getId())))
                .map(v -> new Job(byKey.get(JobKeys.readKey(v.getId())), v.getId())).toList();
    }

    /** 서류 파일마다 최신 버전의 CLASSIFY 작업(그 서류 버전에서 가장 최근 것). 작업이 없는 버전(분류 대상이 아님)은 뺀다. */
    private List<Job> classifies(long incidentId) {
        Map<Long, AiJob> byVersion = jobs.findAllByIncidentIdAndJobTypeIn(incidentId, List.of(JobType.CLASSIFY)).stream()
                .collect(Collectors.toMap(AiJobService::evidenceVersionId, Function.identity(),
                        (a, b) -> a.getId() > b.getId() ? a : b));
        return evidences.findLatestVersions(incidentId).stream().filter(v -> byVersion.containsKey(v.getId()))
                .map(v -> new Job(byVersion.get(v.getId()), v.getId())).toList();
    }

    /** 분류 제안과 그 결과 행. 행의 id가 analysisVersionId다. */
    public record Classified(AiAnalysisVersion version, ClassifySuggestion suggestion) {
    }

    /**
     * 서류 버전 번호별로 가장 최근에 성공한 분류 결과(작업 id가 가장 큰 것). 건너뛰어 DONE이 된 작업은 결과 행이 없어 앞선 결과를 가리지 않는다.
     * 담당자가 이미 확정했는지는 이 결과가 아니라 evidence_files.classification_source가 안다.
     */
    @Transactional(readOnly = true)
    public Map<Long, Classified> classifications(long incidentId) {
        List<Long> jobIds = jobs.findAllByIncidentIdAndJobTypeAndStatusOrderByIdAsc(incidentId, JobType.CLASSIFY,
                JobStatus.DONE).stream().map(AiJob::getId).toList();
        Map<Long, Classified> byVersion = new HashMap<>();
        analyses.findAllByAiJobIdIn(jobIds).stream().sorted(Comparator.comparing(AiAnalysisVersion::getAiJobId))
                .forEach(row -> byVersion.put(AnalysisRows.evidenceVersionIds(row.getAnalysisData()).getFirst(),
                        new Classified(row, AnalysisRows.classification(row.getAnalysisData()))));
        return byVersion;
    }

    /** 사건 목록용 분석 상태. 작업이 하나도 없는 사건도 키를 가진다(PENDING). */
    @Transactional(readOnly = true)
    public Map<Long, AnalysisStatus> analysisStatuses(Collection<Long> incidentIds) {
        Map<Long, List<AiJob>> byIncident = jobs.findAllByIncidentIdInAndJobTypeIn(incidentIds, JobType.ANALYSIS_TYPES)
                .stream().collect(Collectors.groupingBy(AiJob::getIncidentId));
        Map<Long, AnalysisStatus> result = new HashMap<>();
        for (Long incidentId : incidentIds) {
            result.put(incidentId, analysisStatus(byIncident.getOrDefault(incidentId, List.of())));
        }
        return result;
    }

    /**
     * 한 사건의 분석 작업(다섯 종류 전부, 종류별 여러 개)에서 종류마다 최신 작업만 보고 상태를 정한다. DB 없이 도는 순수 함수다.
     * 하나라도 FAILED면 FAILED, 아니면 하나라도 RUNNING이면 RUNNING, 다섯 종류가 모두 있고 모두 DONE이면 DONE, 나머지는 PENDING이다.
     * 제출한 사건은 서류를 다 읽은 뒤 분석 작업이 생기므로 작업이 없는 사건도 대기로 본다.
     */
    static AnalysisStatus analysisStatus(List<AiJob> incidentJobs) {
        Map<JobType, List<AiJob>> byType = incidentJobs.stream().collect(Collectors.groupingBy(AiJob::getJobType));
        List<AiJob> latestJobs = JobType.ANALYSIS_TYPES.stream().map(type -> latest(byType.getOrDefault(type, List.of())))
                .filter(java.util.Objects::nonNull).toList();
        if (latestJobs.stream().anyMatch(j -> j.getStatus() == JobStatus.FAILED)) {
            return AnalysisStatus.FAILED;
        }
        if (latestJobs.stream().anyMatch(j -> j.getStatus() == JobStatus.RUNNING)) {
            return AnalysisStatus.RUNNING;
        }
        boolean allDone = latestJobs.size() == JobType.ANALYSIS_TYPES.size()
                && latestJobs.stream().allMatch(j -> j.getStatus() == JobStatus.DONE);
        return allDone ? AnalysisStatus.DONE : AnalysisStatus.PENDING;
    }

    /** 서류 점검 결과 행, 그 안의 서류별 점검, 그 결과가 사건의 가장 최근 서류 점검 작업(상태 무관)의 것인지 */
    public record DocChecked(AiAnalysisVersion version, List<DocumentCheck> documents, boolean latestJob) {
    }

    /** 사건의 서류 점검 결과. 성공한 결과가 없으면 비어 있다. 최근 작업이 실패해도 이전 성공 결과를 주고 latestJob이 false가 된다. */
    @Transactional(readOnly = true)
    public Optional<DocChecked> docChecks(long incidentId) {
        List<AiJob> all = jobs.findAllByIncidentIdAndJobTypeIn(incidentId, List.of(JobType.DOC_CHECK));
        List<Long> doneIds = all.stream().filter(j -> j.getStatus() == JobStatus.DONE).map(AiJob::getId).toList();
        return pickDocChecks(all, analyses.findAllByAiJobIdIn(doneIds));
    }

    /**
     * 사건의 자율배상 태깅 결과(EMP-28, 직원-35, 36). DOC_CHECK처럼 "반영된 버전" 규칙 없이 성공한 가장 최근 작업의 결과를 쓴다
     * (재태깅해도 담당자 확정을 덮어쓰지 않는 건 EMP-29가 저장할 검토 이력이 맡는다 — 여기는 AI 원본만 준다). 성공한 결과가 없으면 비어 있다.
     */
    @Transactional(readOnly = true)
    public List<com.withwon.integration.ai.dto.TagItem> tags(long incidentId) {
        AiAnalysisVersion row = taggingRows(List.of(incidentId)).get(incidentId);
        return row == null ? List.of() : AnalysisRows.tags(row.getAnalysisData());
    }

    /**
     * 사건마다 태깅 결과 행(성공한 가장 최근 작업의 것, {@link #tags}와 같은 규칙). 비슷한 사례 비교가 여러 사건을 한 번에 본다.
     * 태깅 결과가 없는 사건은 키가 없다. 결과가 있는데 태그가 0개인 사건과 가르려고 tags와 따로 행을 준다.
     */
    @Transactional(readOnly = true)
    public Map<Long, AiAnalysisVersion> taggingRows(Collection<Long> incidentIds) {
        return newestRows(incidentIds, JobType.TAGGING);
    }

    /** 사건마다 사건 분류(수법) 결과 행. 최신 고르기는 {@link #fraudResult}와 같은 규칙(성공한 가장 최근 작업)이다. 결과가 없는 사건은 키가 없다. */
    @Transactional(readOnly = true)
    public Map<Long, AiAnalysisVersion> fraudTypeRows(Collection<Long> incidentIds) {
        return newestRows(incidentIds, JobType.FRAUD_TYPE);
    }

    @Transactional(readOnly = true)
    public Map<Long, FraudType> fraudTypes(Collection<Long> incidentIds) {
        return fraudTypeRows(incidentIds).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey,
                        entry -> AnalysisRows.fraudType(entry.getValue().getAnalysisData()).fraudType()));
    }

    /** 사건마다 담당자가 사건 화면에서 보는 반영된 요약 결과 행({@link #reflection}과 같은 규칙). 요약 결과가 없는 사건은 키가 없다. */
    @Transactional(readOnly = true)
    public Map<Long, AiAnalysisVersion> appliedSummaryRows(Collection<Long> incidentIds) {
        Map<Long, List<AiJob>> byIncident = jobs.findAllByIncidentIdInAndJobTypeIn(incidentIds, List.of(JobType.SUMMARY)).stream()
                .collect(Collectors.groupingBy(AiJob::getIncidentId));
        List<AiAnalysisVersion> rows = analyses.findAllByAiJobIdIn(byIncident.values().stream().flatMap(List::stream).map(AiJob::getId).toList());
        Map<Long, AiAnalysisVersion> applied = new HashMap<>();
        byIncident.forEach((incidentId, typeJobs) -> {
            Set<Long> typeJobIds = typeJobs.stream().map(AiJob::getId).collect(Collectors.toSet());
            AiAnalysisVersion row = reflection(typeJobs, rows.stream().filter(r -> typeJobIds.contains(r.getAiJobId())).toList()).applied();
            if (row != null) {
                applied.put(incidentId, row);
            }
        });
        return applied;
    }

    private Map<Long, AiAnalysisVersion> newestRows(Collection<Long> incidentIds, JobType type) {
        List<Long> doneIds = jobs.findAllByIncidentIdInAndJobTypeIn(incidentIds, List.of(type)).stream()
                .filter(j -> j.getStatus() == JobStatus.DONE).map(AiJob::getId).toList();
        return analyses.findAllByAiJobIdIn(doneIds).stream()
                .collect(Collectors.toMap(AiAnalysisVersion::getIncidentId, Function.identity(),
                        (a, b) -> a.getAiJobId() > b.getAiJobId() ? a : b));
    }

    /** AI 고르기(SIMILAR)의 가장 최근 작업과, 그 작업이 끝났으면 결과 행(DONE이 아니면 null) */
    public record SimilarExplained(AiJob job, AiAnalysisVersion version) {
    }

    /**
     * 사건의 가장 최근 AI 고르기 작업. 반영된 버전 규칙도 승인도 없다(담당자가 요청한 참고 자료라 변경안(AI_CHANGE)이 아니다).
     * 작업이 없으면 비어 있다. 작업이 실패해도 이전 성공 결과는 주지 않는다(입력이 다른 결과를 현재 것으로 보이지 않게).
     */
    @Transactional(readOnly = true)
    public Optional<SimilarExplained> latestSimilar(long incidentId) {
        AiJob job = latest(jobs.findAllByIncidentIdAndJobTypeIn(incidentId, List.of(JobType.SIMILAR)));
        if (job == null) {
            return Optional.empty();
        }
        AiAnalysisVersion row = job.getStatus() == JobStatus.DONE
                ? analyses.findAllByAiJobIdIn(List.of(job.getId())).stream().findFirst()
                        .orElseThrow(() -> new IllegalStateException("DONE인 고르기 작업 " + job.getId() + "의 결과 행이 없음"))
                : null;
        return Optional.of(new SimilarExplained(job, row));
    }

    /** 반영된 버전 규칙 없이 고른 결과 행과, 그 행이 같은 종류의 가장 최근 작업(상태 무관)의 것인지 */
    private record Picked(AiAnalysisVersion row, boolean latestJob) {
    }

    /** rows 중 작업 id가 가장 큰 행. DB 없이 도는 순수 함수다. */
    private static Optional<Picked> pickNewest(List<AiJob> sameTypeJobs, List<AiAnalysisVersion> rows) {
        return rows.stream().max(Comparator.comparing(AiAnalysisVersion::getAiJobId))
                .map(row -> new Picked(row, row.getAiJobId().equals(latest(sameTypeJobs).getId())));
    }

    /** sameTypeJobs 중 DONE인 작업의 결과 행으로 {@link #pickNewest(List, List)}를 고른다. */
    private Optional<Picked> pickNewest(List<AiJob> sameTypeJobs) {
        List<Long> doneIds = sameTypeJobs.stream().filter(j -> j.getStatus() == JobStatus.DONE).map(AiJob::getId).toList();
        return pickNewest(sameTypeJobs, analyses.findAllByAiJobIdIn(doneIds));
    }

    /** jobs는 사건의 서류 점검 작업 전부, rows는 그중 DONE 작업의 결과 행이다. DB 없이 도는 순수 함수다. */
    static Optional<DocChecked> pickDocChecks(List<AiJob> docCheckJobs, List<AiAnalysisVersion> rows) {
        return pickNewest(docCheckJobs, rows)
                .map(p -> new DocChecked(p.row(), AnalysisRows.docChecks(p.row().getAnalysisData()), p.latestJob()));
    }

    /** 같은 사건, 같은 종류의 작업 중 가장 큰 id의 작업. 없으면 null */
    static AiJob latest(List<AiJob> sameTypeJobs) {
        return sameTypeJobs.stream().max(Comparator.comparing(AiJob::getId)).orElse(null);
    }

    /**
     * 같은 사건, 같은 종류의 작업과 결과 행에서 반영된 버전과 대기 변경안을 고른다. DB 없이 도는 순수 함수다.
     * "전" 버전은 그 작업 request_data의 baseAnalysisVersionId이고, 없으면(자동 분석이거나 요청에 넣지 않음) 반영된 버전이다.
     */
    static Reflection reflection(List<AiJob> sameTypeJobs, List<AiAnalysisVersion> rows) {
        List<AiAnalysisVersion> byJobId = rows.stream().sorted(Comparator.comparing(AiAnalysisVersion::getAiJobId)).toList();
        AiAnalysisVersion applied = byJobId.stream().filter(r -> AiAnalysisVersion.REVIEW_APPROVED.equals(r.getReviewStatus()))
                .reduce((first, second) -> second).orElse(byJobId.isEmpty() ? null : byJobId.get(0));
        if (applied == null) {
            return new Reflection(null, List.of());
        }
        Map<Long, AiJob> jobById = sameTypeJobs.stream().collect(Collectors.toMap(AiJob::getId, Function.identity()));
        List<Change> pending = new ArrayList<>();
        for (AiAnalysisVersion row : byJobId) {
            if (AiAnalysisVersion.REVIEW_PENDING.equals(row.getReviewStatus()) && row.getAiJobId() > applied.getAiJobId()) {
                AiJob job = jobById.get(row.getAiJobId());
                String requestData = job.getRequestData();
                Long base = requestData == null ? null : AnalysisRows.baseAnalysisVersionId(requestData);
                pending.add(new Change(row, job, base != null ? base : applied.getId()));
            }
        }
        return new Reflection(applied, pending);
    }
}
