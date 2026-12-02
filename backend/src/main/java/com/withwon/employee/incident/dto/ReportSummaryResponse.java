package com.withwon.employee.incident.dto;

import com.withwon.domain.review.ApplicationReview;

import java.time.LocalDateTime;

public record ReportSummaryResponse(
        Long reportId,
        int versionNo,
        String status,
        LocalDateTime confirmedAt
) {

    public static ReportSummaryResponse from(ApplicationReview review) {
        return new ReportSummaryResponse(
                review.getId(), review.getVersionNo(), review.getStatus(), review.getConfirmedAt());
    }
}
