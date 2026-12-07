package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.stereotype.Component;

/**
 * 고객이 작성 중인 사건에서 서류 파일의 최신 버전을 찾는다. 내용 확인(UploadConfirmationService)과 점검 재시도(UploadPrecheckRetryService)가
 * 같은 규칙으로 본인 사건, 작성 중, 최신 버전을 검사하도록 한 곳에 둔다.
 */
@Component
public class DraftEvidenceFinder {

    private final IncidentRepository incidents;
    private final AiEvidenceRepository evidences;

    public DraftEvidenceFinder(IncidentRepository incidents, AiEvidenceRepository evidences) {
        this.incidents = incidents;
        this.evidences = evidences;
    }

    /**
     * 본인 사건이 아니면 IncidentNotFoundException(404), 임시저장(DRAFT)이 아니면 DraftUpdateNotAllowedException(409),
     * 서류 파일이 사건에 없으면 EvidenceNotFoundException(404), 점검 대상 서류가 아니면 IllegalArgumentException(400)이다.
     */
    public EvidenceVersion findLatestVersion(long customerId, long incidentId, long evidenceFileId) {
        var incident = incidents.findByIdAndCustomer_Id(incidentId, customerId).orElseThrow(IncidentNotFoundException::new);
        if (!incident.isDraft()) {
            throw new DraftUpdateNotAllowedException();
        }
        EvidenceVersion version = evidences.findLatestVersions(incidentId).stream()
                .filter(v -> v.getEvidenceFile().getId().equals(evidenceFileId)).findFirst()
                .orElseThrow(EvidenceNotFoundException::new);
        if (!UploadPrecheckService.isTarget(version)) {
            throw new IllegalArgumentException("Document is not a precheck target: " + evidenceFileId);
        }
        return version;
    }
}
