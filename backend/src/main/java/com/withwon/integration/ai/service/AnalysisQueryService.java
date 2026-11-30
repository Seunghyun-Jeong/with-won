package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.timeline.TimelineEvent;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import com.withwon.integration.ai.dto.IncidentAnalysis.Job;
import com.withwon.integration.ai.dto.IncidentAnalysis.Version;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사건의 분석 결과 조회(직원-8, 명세 EMP-05). 작업 목록, 타임라인과 요약 결과 버전 목록, 보여 줄 요약과 타임라인 항목을 준다.
 * ai_jobs 해석(request_key, 작업 종류)이 AI 패키지가 아는 규칙이라 AiJobService와 따로 여기 둔다.
 *
 * <p>최신은 version_no가 아니라 작업 id로 고른다. 일시적 실패로 다시 대기가 된 옛 작업이 그 사이 생긴 새 작업보다 늦게 끝나면 version_no가 더 커지는데,
 * 작업 id는 만든 순서이고 곧 입력 서류 묶음의 순서이기 때문이다. analysis_data.type으로 찾지 않는다(JSON 네이티브 쿼리에 인덱스가 없고,
 * 작업 상태는 어차피 ai_jobs에서 읽는다).
 *
 * <p>최신 작업이 FAILED, QUEUED, RUNNING이어도 앞의 성공 결과를 같이 준다. AI 실패가 심사 중단으로 이어지면 안 되기 때문이다(직원-8).
 * 그 결과는 최신 자료로 만든 것이 아니라서 outdated로 표시한다.
 *
 * <p>서류 점검(DOC_CHECK)과 태깅(TAGGING) 결과는 명세상 EMP-03/EMP-11, EMP-28 몫이라 여기서 주지 않는다(DB에는 저장한다).
 */
@Service
public class AnalysisQueryService {

    /** 이 API가 결과(versions, summary, events)를 주는 작업 종류. */
    private static final List<JobType> RESULT_TYPES = List.of(JobType.TIMELINE, JobType.SUMMARY);

    private final AiJobRepository jobs;
    private final AiAnalysisVersionRepository analyses;
    private final TimelineEventRepository timelineEvents;
    private final AiEvidenceRepository evidences;

    public AnalysisQueryService(AiJobRepository jobs, AiAnalysisVersionRepository analyses,
            TimelineEventRepository timelineEvents, AiEvidenceRepository evidences) {
        this.jobs = jobs;
        this.analyses = analyses;
        this.timelineEvents = timelineEvents;
        this.evidences = evidences;
    }

    /**
     * versionId가 있으면 그 결과 버전을 보여 준다(TIMELINE이면 events, SUMMARY이면 summary가 그 버전이고 다른 쪽은 최신 성공 결과).
     * 없는 행, 다른 사건의 행, TIMELINE이나 SUMMARY가 아닌 작업의 행은 모두 이 사건의 TIMELINE, SUMMARY 작업 목록에 없어 404다.
     */
    @Transactional(readOnly = true)
    public IncidentAnalysis find(long incidentId, Long versionId) {
        Map<JobType, List<AiJob>> byType = jobs.findAllByIncidentIdAndJobTypeIn(incidentId, JobType.ANALYSIS_TYPES)
                .stream().collect(Collectors.groupingBy(AiJob::getJobType));
        Map<JobType, Pick> picks = new EnumMap<>(JobType.class);
        List<Job> jobList = new ArrayList<>();
        // 네 종류를 다 준다. 실패한 서류 점검, 태깅 작업도 재시도하려면 화면이 jobId를 알아야 하는데 아직 그 결과를 내려주는 API가 없다.
        for (JobType type : JobType.ANALYSIS_TYPES) {
            Pick pick = pick(byType.getOrDefault(type, List.of()));
            picks.put(type, pick);
            if (pick.latest() != null) {
                jobList.add(new Job(pick.latest(), null));
            }
        }
        jobList.addAll(reads(incidentId));

        Map<Long, AiJob> resultJobs = RESULT_TYPES.stream().flatMap(t -> byType.getOrDefault(t, List.of()).stream())
                .collect(Collectors.toMap(AiJob::getId, Function.identity()));
        List<AiAnalysisVersion> rows = analyses.findAllByAiJobIdIn(resultJobs.keySet());
        Map<Long, AiAnalysisVersion> rowByJobId = rows.stream()
                .collect(Collectors.toMap(AiAnalysisVersion::getAiJobId, Function.identity()));

        List<Version> versions = rows.stream()
                .sorted(Comparator.comparing(AiAnalysisVersion::getAiJobId).reversed())
                .map(row -> version(resultJobs.get(row.getAiJobId()), row, picks)).toList();

        AiAnalysisVersion chosen = versionId == null ? null : rows.stream().filter(r -> r.getId().equals(versionId))
                .findFirst().orElseThrow(() -> new AnalysisVersionNotFoundException(versionId));
        JobType chosenType = chosen == null ? null : resultJobs.get(chosen.getAiJobId()).getJobType();

        AiAnalysisVersion summaryRow = chosenType == JobType.SUMMARY ? chosen : doneRow(picks.get(JobType.SUMMARY), rowByJobId);
        AiAnalysisVersion timelineRow = chosenType == JobType.TIMELINE ? chosen : doneRow(picks.get(JobType.TIMELINE), rowByJobId);
        Version summary = summaryRow == null ? null : version(resultJobs.get(summaryRow.getAiJobId()), summaryRow, picks);
        List<TimelineEvent> events = timelineRow == null ? List.of()
                : timelineEvents.findAllByAnalysisVersionIdOrderByIdAsc(timelineRow.getId());
        return new IncidentAnalysis(jobList, versions, summary, events);
    }

    private static Version version(AiJob job, AiAnalysisVersion row, Map<JobType, Pick> picks) {
        return new Version(job, row, !job.getId().equals(picks.get(job.getJobType()).latest().getId()));
    }

    private static AiAnalysisVersion doneRow(Pick pick, Map<Long, AiAnalysisVersion> rowByJobId) {
        if (pick.done() == null) {
            return null;
        }
        AiAnalysisVersion row = rowByJobId.get(pick.done().getId());
        if (row == null) {
            throw new IllegalStateException("DONE인 AI 작업 " + pick.done().getId() + "의 분석 결과 행이 없음");
        }
        return row;
    }

    /** 서류 파일마다 최신 버전의 READ 작업. READ 작업이 없는 버전(다른 형식, 아직 만들지 않은 것)은 뺀다. */
    private List<Job> reads(long incidentId) {
        List<EvidenceVersion> latest = evidences.findLatestVersions(incidentId);
        Map<String, AiJob> byKey = jobs.findAllByRequestKeyIn(latest.stream().map(v -> JobKeys.readKey(v.getId())).toList())
                .stream().collect(Collectors.toMap(AiJob::getRequestKey, Function.identity()));
        return latest.stream().filter(v -> byKey.containsKey(JobKeys.readKey(v.getId())))
                .map(v -> new Job(byKey.get(JobKeys.readKey(v.getId())), v.getId())).toList();
    }

    /** latest는 가장 큰 id의 작업, done은 DONE 중 가장 큰 id의 작업이다. 작업이 없거나 성공한 적이 없으면 null. */
    record Pick(AiJob latest, AiJob done) {
    }

    /** 같은 사건, 같은 종류의 작업들에서 고른다. DB 없이 도는 순수 함수다. */
    static Pick pick(List<AiJob> sameTypeJobs) {
        Comparator<AiJob> byId = Comparator.comparing(AiJob::getId);
        AiJob latest = sameTypeJobs.stream().max(byId).orElse(null);
        AiJob done = sameTypeJobs.stream().filter(j -> j.getStatus() == JobStatus.DONE).max(byId).orElse(null);
        return new Pick(latest, done);
    }
}
