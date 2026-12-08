package com.withwon.integration.ai.service;

import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.integration.ai.dto.EvidenceRef;
import com.withwon.integration.ai.dto.EvidenceReference;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 담당자가 입력한 근거 위치(서류 버전, chunkId)를 서버가 확인해 AI 근거와 같은 저장 모양(EvidenceRef)으로 바꾼다(EMP-09, 타임라인과 불일치가 같이 씀).
 * 서류 버전이 이 사건의 것이 아니면 404, chunkId(extracted_chunks의 seq)가 그 버전에 없으면 400이다.
 * 인용문은 담당자가 쓰지 않아 null이고, 줄이 있는지 서버가 확인했으므로 verified는 true이다.
 * ChunkJson이 extracted_chunks 모양의 주인이라 읽기를 거기 맡기려고 이 패키지에 둔다.
 */
@Service
public class EvidenceRefService {

    private final EvidenceVersionRepository versions;

    public EvidenceRefService(EvidenceVersionRepository versions) {
        this.versions = versions;
    }

    /** references가 null이면 근거 없음이다. */
    public List<EvidenceRef> confirm(long incidentId, List<EvidenceReference> references) {
        if (references == null) {
            return List.of();
        }
        return references.stream().map(r -> confirm(incidentId, r)).toList();
    }

    private EvidenceRef confirm(long incidentId, EvidenceReference reference) {
        EvidenceVersion version = versions.findById(reference.evidenceVersionId())
                .filter(v -> v.getEvidenceFile().getIncident().getId().equals(incidentId))
                .orElseThrow(() -> new ReviewTargetNotFoundException("이 사건의 서류 버전이 아닙니다: " + reference.evidenceVersionId()));
        if (!ChunkJson.hasSeq(version.getExtractedChunks(), reference.chunkId())) {
            throw new ReviewRequestInvalidException(
                    "서류 버전 " + reference.evidenceVersionId() + "에 chunkId " + reference.chunkId() + "이 없습니다.");
        }
        return new EvidenceRef(version.getId(), reference.chunkId(), null, null, true);
    }
}
