package com.withwon.employee.incident.dto;

import com.withwon.domain.amendment.AmendmentRequest;

import java.time.LocalDateTime;

public record AmendmentRequestSummaryResponse(
        Long requestId,
        String requestType,
        String status,
        String reason,
        LocalDateTime reviewedAt
) {

    public static AmendmentRequestSummaryResponse from(AmendmentRequest request) {
        return new AmendmentRequestSummaryResponse(
                request.getId(), request.getRequestType(), request.getStatus(),
                request.getReason(), request.getReviewedAt());
    }
}
