package com.withwon.employee.incident.dto;

import com.withwon.domain.review.ApplicationReview;

import java.time.LocalDateTime;

public record ReportDetailResponse(
        Long reportId,
        int versionNo,
        String status,
        String sections,
        LocalDateTime confirmedAt
) {

    public static ReportDetailResponse from(ApplicationReview review) {
        return new ReportDetailResponse(
                review.getId(), review.getVersionNo(), review.getStatus(),
                review.getReviewData(), review.getConfirmedAt());
    }
}
