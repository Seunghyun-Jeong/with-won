package com.withwon.employee.analysis.service;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.employee.analysis.controller.AiJobResponse;
import com.withwon.employee.analysis.controller.SimilarCasesResponse;
import com.withwon.employee.compensation.service.CompensationCheckItemService;
import com.withwon.employee.compensation.service.CompensationCheckItemService.EffectiveJudgement;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.service.AiJobService;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.SimilarCaseFinder;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 비슷한 사례 조회와 AI 고르기 요청. 담당자 확인이 먼저고, 후보 점수는 SimilarCaseFinder, 작업 만들기는 작업 큐의 주인인 AiJobService가 한다.
 * 현재 사건의 해당 항목은 자율배상 점검의 실효 판정(확정값 우선, 없으면 제안값)이라 점검 쪽(CompensationCheckItemService)에서 받아 넘긴다.
 */
@Service
public class EmployeeSimilarCaseService {

    private final EmployeeIncidentAccessService access;
    private final SimilarCaseFinder finder;
    private final AnalysisQueryService queries;
    private final AiJobService jobService;
    private final CompensationCheckItemService checkItems;

    public EmployeeSimilarCaseService(EmployeeIncidentAccessService access, SimilarCaseFinder finder,
            AnalysisQueryService queries, AiJobService jobService, CompensationCheckItemService checkItems) {
        this.access = access;
        this.finder = finder;
        this.queries = queries;
        this.jobService = jobService;
        this.checkItems = checkItems;
    }

    public SimilarCasesResponse get(Long employeeId, Long incidentId) {
        Incident incident = access.getViewableIncident(employeeId, incidentId);
        EffectiveJudgement judgement = checkItems.effective(incidentId);
        Optional<SimilarCaseFinder.Ranking> ranking = finder.rank(incidentId, judgement.appliedItemCodes());
        if (ranking.isEmpty()) {
            return SimilarCasesResponse.noTagging();
        }
        SimilarInputs inputs = null;
        String blockedReason = null;
        try {
            inputs = finder.inputs(ranking.get());
        } catch (SimilarCaseUnavailableException e) {
            blockedReason = e.getMessage();
        }
        // 지금 후보로 입력을 만들 수 없으면 가장 최근 설명이 지금 입력으로 만든 것이라고 할 수 없다.
        String currentKey = inputs == null ? null : jobService.similarRequestKey(incidentId, inputs);
        SimilarCasesResponse.Explanation explanation = queries.latestSimilar(incidentId)
                .map(e -> SimilarCasesResponse.explanation(e, !e.job().getRequestKey().equals(currentKey), picks(e)))
                .orElse(null);
        return SimilarCasesResponse.ready(ranking.get(), incident.getIncidentNumber(), judgement.usesSuggestion(), explanation,
                blockedReason);
    }

    /** 고른 사례마다 결정은 저장하지 않고 지금 DB의 결정에서 읽는다. 작업이 끝나지 않았으면 없다. */
    private List<SimilarCasesResponse.Pick> picks(AnalysisQueryService.SimilarExplained explained) {
        if (explained.version() == null) {
            return null;
        }
        return queries.similarPicks(explained.version()).stream().map(pick -> {
            SimilarCaseFinder.DecidedCase decided = finder.decidedOf(pick.decisionId());
            return SimilarCasesResponse.pick(pick, decided);
        }).toList();
    }

    /** 응답의 상태는 만든 직후나 같은 입력의 기존 작업의 상태다. 현재 사건의 태깅이나 요약 결과가 없거나 비교할 사례가 없으면 409다. */
    public AiJobResponse requestExplanation(Long employeeId, Long incidentId) {
        access.getAssignedIncident(employeeId, incidentId);
        AiJob job = jobService.createSimilarJob(employeeId, incidentId, checkItems.effective(incidentId).appliedItemCodes());
        return new AiJobResponse(job.getId(), job.getJobType(), job.getStatus());
    }
}
