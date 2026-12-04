package com.withwon.employee.incident.dto;

import com.withwon.domain.supplement.SupplementRequest;

import java.time.LocalDateTime;
import java.util.List;

public record SupplementRequestSummaryResponse(
        Long requestId,
        String status,
        boolean refundTarget,
        boolean compensationTarget,
        LocalDateTime dueAt,
        LocalDateTime sentAt,
        String message,
        List<String> requestedItems,
        List<SupplementCustomerReplyResponse> responses
) {

    public static SupplementRequestSummaryResponse from(SupplementRequest request, List<String> requestedItems,
                                                        List<SupplementCustomerReplyResponse> responses) {
        return new SupplementRequestSummaryResponse(
                request.getId(), request.getStatus(), request.isRefundTarget(),
                request.isCompensationTarget(), request.getDueAt(), request.getSentAt(),
                request.getMessage(), requestedItems, responses);
    }
}
