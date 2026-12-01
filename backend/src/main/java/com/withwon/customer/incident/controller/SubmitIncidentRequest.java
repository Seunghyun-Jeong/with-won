package com.withwon.customer.incident.controller;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SubmitIncidentRequest(
        @NotNull List<Long> applicationIds,
        @NotNull Long version
) {
}
