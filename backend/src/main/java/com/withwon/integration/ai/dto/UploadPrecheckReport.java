package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import java.util.List;

/**
 * 업로드 서류 사전 점검 조회 응답(피해-27). canProceed는 대상 서류가 하나 이상이고 모두 다음으로 갈 수 있을 때만 true이고,
 * 서류마다의 canProceed는 PrecheckStatus가 정한다. 대상은 서류 파일마다 최신 버전 중 신청서와 확인원이다.
 */
public record UploadPrecheckReport(boolean externalAiConsented, boolean canProceed, List<Item> evidences) {
    public boolean canProceedWithVariants() {
        return List.of(DocumentType.RELIEF_APPLICATION, DocumentType.INCIDENT_CONFIRMATION).stream()
                .allMatch(type -> evidences.stream().anyMatch(item -> type.name().equals(item.documentType()) && item.canProceed()));
    }

    public record Item(Long evidenceFileId, Long evidenceVersionId, String documentType, PrecheckStatus status,
            boolean canProceed, List<PrecheckMessage> reasons, List<PrecheckMessage> notices) {
    }
}
