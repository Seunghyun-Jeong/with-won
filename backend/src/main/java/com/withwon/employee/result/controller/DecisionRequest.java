package com.withwon.employee.result.controller;

import com.withwon.integration.ai.dto.EvidenceReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** calculationId는 자율배상 APPROVE에만 필요하다. */
public record DecisionRequest(
        @NotBlank String decisionType,
        Long calculationId,
        @NotBlank String reason,
        @NotBlank String publicReason,
        @Valid List<EvidenceReference> evidenceReferences,
        @NotNull Long version
) {
}
