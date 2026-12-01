package com.withwon.customer.incident.controller;

import com.withwon.domain.amendment.AmendmentRequest;

import java.time.LocalDateTime;

public record CustomerAmendmentResponse(
        Long requestId,
        String amendmentStatus,
        LocalDateTime submittedAt,
        Long version
) {
    public static CustomerAmendmentResponse from(AmendmentRequest request) {
        return new CustomerAmendmentResponse(
                request.getId(), request.getStatus(),
                request.getCreatedAt() == null ? LocalDateTime.now() : request.getCreatedAt(),
                request.getIncidentVersion());
    }
}
