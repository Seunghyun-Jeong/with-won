package com.withwon.employee.incident.dto;

import com.withwon.domain.evidence.EvidenceVersion;

public record SupplementEvidenceFileResponse(
        Long evidenceFileId,
        Long evidenceVersionId,
        String fileName,
        String documentType
) {

    public static SupplementEvidenceFileResponse from(EvidenceVersion version) {
        return new SupplementEvidenceFileResponse(
                version.getEvidenceFile().getId(), version.getId(),
                version.getOriginalName(), version.getEvidenceFile().getDocumentType());
    }
}
