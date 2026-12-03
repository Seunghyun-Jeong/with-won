package com.withwon.employee.result.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** reason은 왜 정정하는지(정정 사유)이고, revisedDecision의 reason/publicReason은 새 결정 자체의 사유다. */
public record DecisionRevisionRequest(
        @NotNull Long decisionId,
        @NotNull @Valid RevisedDecisionInput revisedDecision,
        @NotBlank String reason,
        @NotNull Long version
) {
}
