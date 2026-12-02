package com.withwon.employee.incident.dto;

import com.withwon.domain.application.ApplicationFormVersion;

public record ApplicationFormVersionSummaryResponse(
        Long formVersionId,
        Long applicationId,
        Integer versionNo,
        String versionType,
        String formData,
        String schemaVersion
) {

    public static ApplicationFormVersionSummaryResponse from(ApplicationFormVersion formVersion) {
        return new ApplicationFormVersionSummaryResponse(
                formVersion.getId(),
                formVersion.getApplication().getId(),
                formVersion.getVersionNo(),
                formVersion.getVersionType(),
                formVersion.getFormData(),
                formVersion.getSchemaVersion());
    }
}
