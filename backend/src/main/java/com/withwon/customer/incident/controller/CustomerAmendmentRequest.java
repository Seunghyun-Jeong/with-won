package com.withwon.customer.incident.controller;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record CustomerAmendmentRequest(
        String amendmentType,
        List<Long> applicationIds,
        String reason,
        JsonNode changes,
        List<Long> evidenceVersionIds,
        Long version
) {
}
