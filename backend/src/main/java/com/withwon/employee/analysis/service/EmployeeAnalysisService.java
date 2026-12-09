package com.withwon.employee.analysis.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobNotFoundException;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.bank.BankSecurityEventRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.employee.analysis.controller.AiJobResponse;
import com.withwon.employee.analysis.controller.AiJobStatusResponse;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse;
import com.withwon.employee.review.service.DiscrepancyReviewService;
import com.withwon.integration.ai.dto.AiJobRequest;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import com.withwon.integration.ai.service.AiJobService;
import com.withwon.integration.ai.service.AnalysisQueryService;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class EmployeeAnalysisService {

    private final EmployeeIncidentAccessService access;
    private final AnalysisQueryService queries;
    private final AiJobService jobService;
    private final AiJobRepository jobs;
    private final AiAnalysisVersionRepository analyses;
    private final DiscrepancyReviewService discrepancies;
    private final BankSecurityEventRepository bankSecurityEvents;

    public EmployeeAnalysisService(EmployeeIncidentAccessService access, AnalysisQueryService queries,
            AiJobService jobService, AiJobRepository jobs, AiAnalysisVersionRepository analyses,
            DiscrepancyReviewService discrepancies, BankSecurityEventRepository bankSecurityEvents) {
        this.access = access;
        this.queries = queries;
        this.jobService = jobService;
        this.jobs = jobs;
        this.analyses = analyses;
        this.discrepancies = discrepancies;
        this.bankSecurityEvents = bankSecurityEvents;
    }

    public IncidentAnalysisResponse get(Long employeeId, Long incidentId, Long versionId) {
        Incident incident = access.getViewableIncident(employeeId, incidentId);
        IncidentAnalysis analysis = queries.find(incidentId, versionId);
        return IncidentAnalysisResponse.from(analysis,
                analysis.summary() == null ? List.of() : discrepancies.view(incidentId, analysis.summary().version()),
                bankSecurityEvents.findAllByCustomerIdOrderByOccurredAtAsc(incident.getCustomer().getId()));
    }

    /**
     * 같은 입력으로 실패한 작업만 재시도한다. 추가 서류는 이 API가 아니라, 서류 읽기가 끝날 때 새 서류 묶음으로 분석 작업이 자동으로
     * 생기는 것으로 반영한다(직원-4, 11-30 결정). 담당자가 범위나 요청문을 정하는 재분석은 createJob(직원-22, EMP-06)이 맡는다.
     * 처리는 다음 폴러 실행이 한다. 응답의 QUEUED는 retryFailed가 성공했을 때의 상태다.
     */
    public AiJobResponse retry(Long employeeId, Long jobId) {
        AiJob job = jobs.findById(jobId).orElseThrow(() -> new AiJobNotFoundException(jobId));
        access.getAssignedIncident(employeeId, job.getIncidentId());
        jobService.retryFailed(jobId);
        return new AiJobResponse(jobId, job.getJobType(), JobStatus.QUEUED);
    }

    /**
     * 담당자가 요청문과 범위를 정해 재분석 작업을 만든다(직원-22, EMP-06). 담당자 확인이 먼저고, 같은 키 재요청 확인과 검증은 작업 큐의 주인인 AiJobService가 한다.
     * 응답의 상태는 만든 직후나 재전송한 시점의 작업 상태다.
     */
    public AiJobResponse createJob(Long employeeId, Long incidentId, String idempotencyKey, AiJobRequest request) {
        access.getAssignedIncident(employeeId, incidentId);
        AiJob job = jobService.createManualJob(employeeId, incidentId, idempotencyKey, request);
        return new AiJobResponse(job.getId(), job.getJobType(), job.getStatus());
    }

    /** 작업이 속한 사건의 담당자나 열람 권한자만 상태를 본다(직원-22, EMP-07). 실패한 작업도 예외 없이 상태로 준다. */
    public AiJobStatusResponse getJob(Long employeeId, Long jobId) {
        AiJob job = jobs.findById(jobId).orElseThrow(() -> new AiJobNotFoundException(jobId));
        access.getViewableIncident(employeeId, job.getIncidentId());
        return new AiJobStatusResponse(job.getId(), job.getJobType(), job.getStatus(), result(job),
                JobError.reasonOf(job.getErrorCode()));
    }

    private AiJobStatusResponse.Result result(AiJob job) {
        JobType type = job.getJobType();
        if (job.getStatus() != JobStatus.DONE || !(JobType.ANALYSIS_TYPES.contains(type) || type == JobType.CLASSIFY)) {
            return null;
        }
        Optional<AiAnalysisVersion> row = analyses.findAllByAiJobIdIn(List.of(job.getId())).stream().findFirst();
        if (row.isEmpty() && type == JobType.CLASSIFY) {
            return null; // 돌기 전에 담당자가 종류를 정해 건너뛴 분류 작업은 결과 행이 없다.
        }
        return new AiJobStatusResponse.Result(row
                .orElseThrow(() -> new IllegalStateException("DONE인 AI 작업 " + job.getId() + "의 분석 결과 행이 없음")).getId());
    }
}
