package com.withwon.employee.incident.dto;

import com.withwon.domain.supplement.SupplementRequest;

import java.time.LocalDateTime;

public record SupplementRequestSummaryResponse(
        Long requestId,
        String status,
        boolean refundTarget,
        boolean compensationTarget,
        LocalDateTime dueAt,
        LocalDateTime sentAt
) {

    public static SupplementRequestSummaryResponse from(SupplementRequest request) {
        return new SupplementRequestSummaryResponse(
                request.getId(), request.getStatus(), request.isRefundTarget(),
                request.isCompensationTarget(), request.getDueAt(), request.getSentAt());
    }
}
