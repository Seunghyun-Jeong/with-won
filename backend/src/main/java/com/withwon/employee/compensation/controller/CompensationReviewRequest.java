package com.withwon.employee.compensation.controller;

import com.withwon.integration.ai.dto.EvidenceReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record CompensationReviewRequest(
        @NotEmpty @Valid List<ItemInput> items,
        boolean complete,
        String reason,
        @NotNull Long version
) {

    /** incidentTransactionId는 사건 범위 항목이면 null, 거래 범위 항목이면 필수다. */
    public record ItemInput(
            @NotBlank String itemCode,
            Long incidentTransactionId,
            @NotBlank String employeeResult,
            String reason,
            @Valid List<EvidenceReference> evidenceReferences
    ) {
    }
}
