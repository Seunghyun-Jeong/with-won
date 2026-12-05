package com.withwon.employee.analysis.service;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.employee.analysis.controller.AiJobResponse;
import com.withwon.employee.analysis.controller.SimilarCasesResponse;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.service.AiJobService;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.SimilarCaseFinder;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** 비슷한 사례 조회와 AI 비교 설명 요청. 담당자 확인이 먼저고, 점수는 SimilarCaseFinder, 작업 만들기는 작업 큐의 주인인 AiJobService가 한다. */
@Service
public class EmployeeSimilarCaseService {

    private final EmployeeIncidentAccessService access;
    private final SimilarCaseFinder finder;
    private final AnalysisQueryService queries;
    private final AiJobService jobService;

    public EmployeeSimilarCaseService(EmployeeIncidentAccessService access, SimilarCaseFinder finder,
            AnalysisQueryService queries, AiJobService jobService) {
        this.access = access;
        this.finder = finder;
        this.queries = queries;
        this.jobService = jobService;
    }

    public SimilarCasesResponse get(Long employeeId, Long incidentId) {
        Incident incident = access.getAssignedIncident(employeeId, incidentId);
        Optional<SimilarCaseFinder.Ranking> ranking = finder.rank(incidentId);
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
        // 지금 상위 3건의 입력을 만들 수 없으면 가장 최근 설명이 지금 입력으로 만든 것이라고 할 수 없다.
        String currentKey = inputs == null ? null : jobService.similarRequestKey(incidentId, inputs);
        SimilarCasesResponse.Explanation explanation = queries.latestSimilar(incidentId)
                .map(e -> SimilarCasesResponse.explanation(e, !e.job().getRequestKey().equals(currentKey))).orElse(null);
        return SimilarCasesResponse.ready(ranking.get(), incident.getIncidentNumber(), explanation, blockedReason);
    }

    /** 응답의 상태는 만든 직후나 같은 입력의 기존 작업의 상태다. 현재 사건의 태깅 결과가 없거나 비교할 사례가 없으면 409다. */
    public AiJobResponse requestExplanation(Long employeeId, Long incidentId) {
        access.getAssignedIncident(employeeId, incidentId);
        AiJob job = jobService.createSimilarJob(employeeId, incidentId);
        return new AiJobResponse(job.getId(), job.getJobType(), job.getStatus());
    }
}
