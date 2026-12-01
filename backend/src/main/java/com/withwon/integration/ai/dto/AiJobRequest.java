package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.AnalysisScope;
import com.withwon.domain.ai.JobType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 담당자의 AI 작업 생성 요청 본문(EMP-06). 컨트롤러가 그대로 받아 AiJobService에 넘기고, request_hash는 이 본문의 해시다.
 * instruction 최대 1000자는 명세에 없어 우리가 정한 값이다(LLM 입력과 call_history에 그대로 실려 길이를 막아 둠).
 * version은 사건 버전(incidents.version)이다.
 */
public record AiJobRequest(@NotNull JobType jobType, AnalysisScope scope, List<Long> evidenceVersionIds,
        @Size(max = 1000) String instruction, Long baseAnalysisVersionId, @NotNull Long version) {
}
