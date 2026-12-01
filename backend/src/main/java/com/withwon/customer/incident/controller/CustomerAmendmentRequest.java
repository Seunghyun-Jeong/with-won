package com.withwon.customer.incident.controller;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CustomerAmendmentRequest(
        @NotBlank
        String amendmentType,
        @NotEmpty
        List<Long> applicationIds,
        @NotBlank
        String reason,
        @NotNull
        JsonNode changes,
        @NotNull
        List<Long> evidenceVersionIds,
        @NotNull
        Long version
) {
}
