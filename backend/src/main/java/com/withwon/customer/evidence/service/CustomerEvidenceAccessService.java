package com.withwon.customer.evidence.service;

import com.withwon.customer.evidence.controller.EvidenceDeletionNotAllowedException;
import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.evidence.MaskedEvidenceCopies;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CustomerEvidenceAccessService {

    private final IncidentRepository incidentRepository;
    private final EvidenceFileRepository evidenceFileRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final EvidenceStorage evidenceStorage;
    private final MaskedEvidenceCopies maskedCopies;

    public CustomerEvidenceAccessService(IncidentRepository incidentRepository,
                                         EvidenceFileRepository evidenceFileRepository,
                                         EvidenceVersionRepository evidenceVersionRepository,
                                         EvidenceStorage evidenceStorage,
                                         MaskedEvidenceCopies maskedCopies) {
        this.incidentRepository = incidentRepository;
        this.evidenceFileRepository = evidenceFileRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.evidenceStorage = evidenceStorage;
        this.maskedCopies = maskedCopies;
    }

    @Transactional(readOnly = true)
    public DownloadedEvidence load(Long customerId, Long incidentId, Long evidenceFileId) {
        EvidenceFile evidenceFile = findEvidence(customerId, incidentId, evidenceFileId);
        EvidenceVersion version = latestVersion(customerId, evidenceFileId);
        return new DownloadedEvidence(evidenceFile, version, openOriginal(version));
    }

    /**
     * 미리보기용. 사본을 만드는 형식은 사본만 주고, 사본이 없으면 원본으로 대신하지 않고 409로 알린다.
     * 녹음이나 txt처럼 사본이 없는 형식은 원본을 준다.
     */
    @Transactional(readOnly = true)
    public PreviewEvidence loadPreview(Long customerId, Long incidentId, Long evidenceFileId) {
        findEvidence(customerId, incidentId, evidenceFileId);
        EvidenceVersion version = latestVersion(customerId, evidenceFileId);
        if (!MaskedEvidenceCopies.isTarget(version.getMimeType())) {
            return new PreviewEvidence(openOriginal(version), version.getMimeType(), version.getOriginalName(),
                    version.getSizeBytes(), false);
        }
        var copy = maskedCopies.open(version, EvidenceNotFoundException::new);
        return new PreviewEvidence(copy.resource(), copy.mimeType(), copy.fileName(), copy.sizeBytes(), true);
    }

    private EvidenceVersion latestVersion(Long customerId, Long evidenceFileId) {
        return evidenceVersionRepository
                .findAllByEvidenceFile_IdAndEvidenceFile_Incident_Customer_IdOrderByVersionNoDesc(
                        evidenceFileId, customerId)
                .stream()
                .findFirst()
                .orElseThrow(EvidenceNotFoundException::new);
    }

    private Resource openOriginal(EvidenceVersion version) {
        Resource resource = evidenceStorage.load(version.getStorageKey());
        if (!resource.exists() || !resource.isReadable()) {
            throw new EvidenceNotFoundException();
        }
        return resource;
    }

    @Transactional
    public void delete(Long customerId, Long incidentId, Long evidenceFileId) {
        var incident = incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId)
                .orElseThrow(EvidenceNotFoundException::new);
        if (!incident.isDraft()) {
            throw new EvidenceDeletionNotAllowedException();
        }
        EvidenceFile evidenceFile = findEvidence(customerId, incidentId, evidenceFileId);
        List<EvidenceVersion> versions = evidenceVersionRepository
                .findAllByEvidenceFile_IdAndEvidenceFile_Incident_Customer_IdOrderByVersionNoDesc(
                        evidenceFileId, customerId);
        evidenceVersionRepository.deleteAllByEvidenceFile_Id(evidenceFileId);
        evidenceFileRepository.delete(evidenceFile);
        versions.forEach(version -> {
            evidenceStorage.delete(version.getStorageKey());
            if (version.getMaskedStorageKey() != null) {
                evidenceStorage.delete(version.getMaskedStorageKey());
            }
        });
    }

    private EvidenceFile findEvidence(Long customerId, Long incidentId, Long evidenceFileId) {
        return evidenceFileRepository
                .findByIdAndIncident_IdAndIncident_Customer_Id(evidenceFileId, incidentId, customerId)
                .orElseThrow(EvidenceNotFoundException::new);
    }

    public record DownloadedEvidence(EvidenceFile evidenceFile,
                                     EvidenceVersion version,
                                     Resource resource) {
    }

    public record PreviewEvidence(Resource resource, String mimeType, String fileName, long sizeBytes, boolean masked) {
    }
}
