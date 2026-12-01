package com.withwon.customer.incident.controller;

import com.fasterxml.jackson.databind.JsonNode;

public record CustomerAmendmentRequest(
        Long version,
        Long applicationId,
        String amendmentType,
        String reason,
        JsonNode changeData
) {
}
