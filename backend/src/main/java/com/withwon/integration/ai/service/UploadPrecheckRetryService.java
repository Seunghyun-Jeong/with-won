package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.evidence.controller.UploadConfirmationConflictException;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobNotRetryableException;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import org.springframework.stereotype.Service;

/**
 * 점검 불가(UNAVAILABLE)가 된 서류의 점검을 고객이 다시 돌린다(피해-27). 큐 규칙은 AiJobService.retryFailed가 갖고 있어서 여기서는
 * 어느 작업을 되살릴지만 고른다. 읽기(READ)가 실패했으면 READ를, 읽기는 됐고 점검(PRECHECK)이 실패했으면 PRECHECK를 되살린다.
 * 작업은 다음 runOnce가 처리하고, 돌려주는 조회 결과에서는 그 서류가 CHECKING이다. 트랜잭션을 묶지 않는 것은 되살린 작업 상태를
 * 바로 다시 읽어야 해서다(영속성 컨텍스트에 FAILED가 남으면 안 된다).
 */
@Service
public class UploadPrecheckRetryService {

    private final DraftEvidenceFinder finder;
    private final UploadPrecheckQueryService query;
    private final AiJobRepository jobs;
    private final AiJobService jobService;

    public UploadPrecheckRetryService(DraftEvidenceFinder finder, UploadPrecheckQueryService query, AiJobRepository jobs,
            AiJobService jobService) {
        this.finder = finder;
        this.query = query;
        this.jobs = jobs;
        this.jobService = jobService;
    }

    /**
     * 사건, 작성 중, 최신 버전 검사는 DraftEvidenceFinder와 같다. 서류가 UNAVAILABLE이 아니거나 되살릴 FAILED 작업이 없거나
     * 큐가 재시도를 거절하면(더 최근 작업이 있음 등) UploadConfirmationConflictException(409, PRECHECK_RETRY_NOT_ALLOWED)이다.
     */
    public UploadPrecheckReport retry(long customerId, long incidentId, long evidenceFileId) {
        EvidenceVersion version = finder.findLatestVersion(customerId, incidentId, evidenceFileId);
        PrecheckStatus status = query.read(customerId, incidentId).evidences().stream()
                .filter(i -> i.evidenceFileId().equals(evidenceFileId)).findFirst().orElseThrow(EvidenceNotFoundException::new).status();
        if (status != PrecheckStatus.UNAVAILABLE) {
            throw notAllowed("Precheck cannot be retried in status " + status);
        }
        AiJob failed = failedJob(UploadPrecheckQueryService.readKey(version));
        if (failed == null) {
            failed = failedJob(UploadPrecheckQueryService.precheckKey(version));
        }
        if (failed == null) {
            throw notAllowed("No failed job to retry for evidence file " + evidenceFileId);
        }
        try {
            jobService.retryFailed(failed.getId());
        } catch (AiJobNotRetryableException e) {
            throw notAllowed(e.getMessage());
        }
        return query.read(customerId, incidentId);
    }

    private AiJob failedJob(String requestKey) {
        return jobs.findByRequestKey(requestKey).filter(j -> j.getStatus() == JobStatus.FAILED).orElse(null);
    }

    private static UploadConfirmationConflictException notAllowed(String message) {
        return new UploadConfirmationConflictException(UploadConfirmationConflictException.RETRY_NOT_ALLOWED, message);
    }
}
