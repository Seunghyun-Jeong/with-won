package com.withwon.employee.result.controller;

import com.withwon.integration.ai.dto.EvidenceReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/** 정정 후 새 결정 내용. EMP-32 DecisionRequest와 같은 모양이고(둘 다 decisions 행 하나를 만든다), version은 바깥 요청의 것을 쓴다. */
public record RevisedDecisionInput(
        @NotBlank String decisionType,
        Long calculationId,
        @NotBlank String reason,
        @NotBlank String publicReason,
        @Valid List<EvidenceReference> evidenceReferences
) {
}
