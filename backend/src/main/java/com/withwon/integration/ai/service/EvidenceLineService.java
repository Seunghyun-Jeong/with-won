package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.EvidenceLine;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 직원 화면이 근거 줄의 원본 위치(쪽, 비율 bbox, 글)를 보여 주려고 extracted_chunks에서 seq로 줄을 읽는다.
 * ChunkJson이 extracted_chunks 모양의 주인이라 읽기를 거기 맡기려고 이 패키지에 둔다.
 */
@Service
public class EvidenceLineService {

    /** 없는 seq는 결과에서 빠진다. extractedChunks가 null(아직 추출 전)이면 빈 목록이다. */
    public List<EvidenceLine> lines(String extractedChunks, Collection<Integer> seqs) {
        return ChunkJson.linesBySeq(extractedChunks, seqs);
    }
}
