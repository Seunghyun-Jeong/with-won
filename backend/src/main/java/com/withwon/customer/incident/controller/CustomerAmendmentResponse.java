package com.withwon.customer.incident.controller;

import com.withwon.domain.amendment.AmendmentRequest;

import java.time.LocalDateTime;

public record CustomerAmendmentResponse(
        Long amendmentRequestId,
        String amendmentType,
        String status,
        LocalDateTime createdAt
) {
    public static CustomerAmendmentResponse from(AmendmentRequest request) {
        return new CustomerAmendmentResponse(
                request.getId(), request.getRequestType(), request.getStatus(), request.getCreatedAt());
    }
}
