package com.withwon.employee.analysis.service;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobNotFoundException;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.employee.analysis.controller.AiJobResponse;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse;
import com.withwon.integration.ai.service.AiJobService;
import com.withwon.integration.ai.service.AnalysisQueryService;
import org.springframework.stereotype.Service;

@Service
public class EmployeeAnalysisService {

    private final EmployeeIncidentAccessService access;
    private final AnalysisQueryService queries;
    private final AiJobService jobService;
    private final AiJobRepository jobs;

    public EmployeeAnalysisService(EmployeeIncidentAccessService access, AnalysisQueryService queries,
            AiJobService jobService, AiJobRepository jobs) {
        this.access = access;
        this.queries = queries;
        this.jobService = jobService;
        this.jobs = jobs;
    }

    public IncidentAnalysisResponse get(Long employeeId, Long incidentId, Long versionId) {
        access.getAssignedIncident(employeeId, incidentId);
        return IncidentAnalysisResponse.from(queries.find(incidentId, versionId));
    }

    /**
     * 같은 입력으로 실패한 작업만 재시도한다. 추가 서류는 이 API가 아니라, 서류 읽기가 끝날 때 새 서류 묶음으로 분석 작업이 자동으로
     * 생기는 것으로 반영한다(직원-4, 11-30 결정). 담당자가 시점이나 지시문을 정하는 재분석은 직원-22(EMP-06)가 맡는다.
     * 처리는 다음 폴러 실행이 한다. 응답의 QUEUED는 retryFailed가 성공했을 때의 상태다.
     */
    public AiJobResponse retry(Long employeeId, Long jobId) {
        AiJob job = jobs.findById(jobId).orElseThrow(() -> new AiJobNotFoundException(jobId));
        access.getAssignedIncident(employeeId, job.getIncidentId());
        jobService.retryFailed(jobId);
        return new AiJobResponse(jobId, job.getJobType(), JobStatus.QUEUED);
    }
}
