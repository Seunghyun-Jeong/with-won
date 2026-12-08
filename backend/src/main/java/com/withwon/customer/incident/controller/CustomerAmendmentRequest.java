package com.withwon.customer.incident.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public record CustomerAmendmentRequest(
        @NotBlank
        String amendmentType,
        @NotEmpty
        List<Long> applicationIds,
        @NotBlank
        String reason,
        @NotNull
        Map<String, Object> changes,
        @NotNull
        List<Long> evidenceVersionIds,
        @NotNull
        Long version
) {
}
