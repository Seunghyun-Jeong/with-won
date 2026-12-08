package com.withwon.employee.review.controller;

import com.withwon.integration.ai.dto.EvidenceReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/** DISCREPANCY payload. discrepancyId는 "{요약 결과 버전 id}-{checks 인덱스}" 모양이다. */
public record DiscrepancyPayload(@NotBlank String discrepancyId, @NotBlank String confirmedValue,
        @Valid List<EvidenceReference> evidenceReferences) implements ReviewPayload {
}
