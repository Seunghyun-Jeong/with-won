package com.withwon.customer.incident.controller;

import com.withwon.domain.supplement.SupplementResponse;

import java.time.LocalDateTime;
import java.util.List;

public record SupplementResponseResult(
        Long supplementResponseId,
        Long supplementRequestId,
        LocalDateTime submittedAt,
        List<Long> newFormVersionIds,
        Long analysisJobId,
        String status,
        Long version
) {
    public static SupplementResponseResult from(SupplementResponse response) {
        return new SupplementResponseResult(
                response.getId(), response.getSupplementRequestId(), response.getSubmittedAt(),
                List.of(), null, "RESPONDED", null);
    }

    public static SupplementResponseResult from(
            com.withwon.customer.incident.service.CustomerSupplementResponseService.SubmissionResult result) {
        SupplementResponse response = result.response();
        return new SupplementResponseResult(
                response.getId(), response.getSupplementRequestId(), response.getSubmittedAt(),
                result.newFormVersionIds(), null, "RESPONDED", result.version());
    }
}
