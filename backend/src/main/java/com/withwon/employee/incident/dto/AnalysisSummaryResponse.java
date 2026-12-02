package com.withwon.employee.incident.dto;

import com.withwon.domain.ai.AiAnalysisVersion;

public record AnalysisSummaryResponse(
        int versionNo,
        String analysisData,
        String reviewStatus
) {

    public static AnalysisSummaryResponse from(AiAnalysisVersion version) {
        return new AnalysisSummaryResponse(
                version.getVersionNo(), version.getAnalysisData(), version.getReviewStatus());
    }
}
