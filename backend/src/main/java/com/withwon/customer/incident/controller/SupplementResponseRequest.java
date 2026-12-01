package com.withwon.customer.incident.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SupplementResponseRequest(
        @NotEmpty List<@Valid ApplicationUpdate> applicationUpdates,
        String message,
        @NotNull List<Long> evidenceVersionIds,
        @NotNull Long version
) {
    /** Uses the same shape as the CUS-04 relief application form. */
    public record ApplicationUpdate(
            @NotNull Long applicationId,
            @NotNull @Valid ReliefApplicationFormRequest compensationForm) {
    }
}
