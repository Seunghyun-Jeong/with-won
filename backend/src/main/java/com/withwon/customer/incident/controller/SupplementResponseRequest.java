package com.withwon.customer.incident.controller;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record SupplementResponseRequest(
        List<ApplicationUpdate> applicationUpdates,
        String message,
        List<Long> evidenceVersionIds,
        Long version
) {
    public record ApplicationUpdate(Long applicationId, JsonNode compensationForm) {
    }
}
