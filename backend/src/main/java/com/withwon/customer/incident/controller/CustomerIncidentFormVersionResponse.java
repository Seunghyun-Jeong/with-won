package com.withwon.customer.incident.controller;

import com.withwon.domain.application.ApplicationFormVersion;

public record CustomerIncidentFormVersionResponse(
        Long formVersionId,
        Long applicationId,
        Integer versionNo,
        String versionType,
        String formData,
        String schemaVersion
) {

    public static CustomerIncidentFormVersionResponse from(ApplicationFormVersion formVersion) {
        return new CustomerIncidentFormVersionResponse(
                formVersion.getId(),
                formVersion.getApplication().getId(),
                formVersion.getVersionNo(),
                formVersion.getVersionType(),
                formVersion.getFormData(),
                formVersion.getSchemaVersion());
    }
}
