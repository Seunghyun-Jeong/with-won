package com.withwon.employee.incident.dto;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.integration.ai.service.PersonalInfoMask;

public record AnalysisSummaryResponse(
        int versionNo,
        String analysisData,
        String reviewStatus
) {

    public static AnalysisSummaryResponse from(AiAnalysisVersion version) {
        return new AnalysisSummaryResponse(
                version.getVersionNo(), PersonalInfoMask.maskJson(version.getAnalysisData()), version.getReviewStatus());
    }
}
