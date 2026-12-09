package com.withwon.employee.evidence.service;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.evidence.MaskedEvidenceCopies;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.employee.evidence.controller.EvidenceNotFoundException;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// EMP-12: 담당자만 증빙을 열람한다. 기본은 개인정보를 가린 사본이고, 원본은 original=true일 때만 열며 VIEW_ORIGINAL로 기록한다.
// evidenceVersionId를 지정하면 그 파일·사건 소속인지 검증하고, 지정하지 않으면 가장 최신 버전을 내려준다.
@Service
public class EmployeeEvidenceAccessService {

    private final EmployeeIncidentAccessService incidentAccess;
    private final EvidenceFileRepository evidenceFileRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final EvidenceStorage evidenceStorage;
    private final AuditLogRepository auditLogRepository;
    private final MaskedEvidenceCopies maskedCopies;

    public EmployeeEvidenceAccessService(EmployeeIncidentAccessService incidentAccess,
                                        EvidenceFileRepository evidenceFileRepository,
                                        EvidenceVersionRepository evidenceVersionRepository,
                                        EvidenceStorage evidenceStorage,
                                        AuditLogRepository auditLogRepository,
                                        MaskedEvidenceCopies maskedCopies) {
        this.incidentAccess = incidentAccess;
        this.evidenceFileRepository = evidenceFileRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.evidenceStorage = evidenceStorage;
        this.auditLogRepository = auditLogRepository;
        this.maskedCopies = maskedCopies;
    }

    @Transactional
    public DownloadedEvidence load(Long employeeId, Long incidentId, Long evidenceFileId, Long evidenceVersionId,
                                   boolean original) {
        // 마스킹 사본은 열람 권한자도 열고, 원본은 담당자만 연다.
        if (original) {
            incidentAccess.getAssignedIncident(employeeId, incidentId);
        } else {
            incidentAccess.getViewableIncident(employeeId, incidentId);
        }

        EvidenceFile evidenceFile = evidenceFileRepository.findByIdAndIncident_Id(evidenceFileId, incidentId)
                .orElseThrow(EvidenceNotFoundException::new);

        EvidenceVersion version = evidenceVersionId != null
                ? evidenceVersionRepository.findByIdAndEvidenceFile_Id(evidenceVersionId, evidenceFileId)
                        .orElseThrow(EvidenceNotFoundException::new)
                : evidenceVersionRepository.findAllByEvidenceFile_IdOrderByVersionNoDesc(evidenceFileId).stream()
                        .findFirst()
                        .orElseThrow(EvidenceNotFoundException::new);

        if (original) {
            Resource resource = open(version);
            auditLogRepository.save(AuditLog.of(incidentId, employeeId, "VIEW_ORIGINAL", "EVIDENCE_VERSION", version.getId()));
            return new DownloadedEvidence(resource, version.getMimeType(), version.getOriginalName(), version.getSizeBytes());
        }
        MaskedEvidenceCopies.Copy copy = maskedCopies.open(version, EvidenceNotFoundException::new);
        auditLogRepository.save(AuditLog.of(incidentId, employeeId, "VIEW", "EVIDENCE_VERSION", version.getId()));
        return new DownloadedEvidence(copy.resource(), copy.mimeType(), copy.fileName(), copy.sizeBytes());
    }

    // 담당자나 열람 권한자에게, 그 사건의 서류 버전만 돌려준다(다른 사건이거나 없으면 404).
    @Transactional(readOnly = true)
    public EvidenceVersion findVersion(Long employeeId, Long incidentId, Long evidenceVersionId) {
        incidentAccess.getViewableIncident(employeeId, incidentId);
        return evidenceVersionRepository.findByIdAndEvidenceFile_Incident_Id(evidenceVersionId, incidentId)
                .orElseThrow(EvidenceNotFoundException::new);
    }

    public Resource open(EvidenceVersion version) {
        Resource resource = evidenceStorage.load(version.getStorageKey());
        if (!resource.exists() || !resource.isReadable()) {
            throw new EvidenceNotFoundException();
        }
        return resource;
    }

    /** 사본이 없으면(읽는 중, 사본 생성 실패, 사본 기능 이전에 올라온 서류) 원본으로 대신하지 않고 409로 알린다. */
    public Resource openMaskedCopy(EvidenceVersion version) {
        return maskedCopies.open(version, EvidenceNotFoundException::new).resource();
    }

    public record DownloadedEvidence(Resource resource, String mimeType, String fileName, long sizeBytes) {
    }
}
