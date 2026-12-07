package com.withwon.employee.incident.dto;

import com.withwon.domain.application.Application;

public record ApplicationSummaryResponse(
        Long applicationId,
        String applicationType,
        String status,
        boolean terminal
) {

    public static ApplicationSummaryResponse from(Application application) {
        return new ApplicationSummaryResponse(
                application.getId(), application.getApplicationType(), application.getStatus(), application.isTerminal());
    }
}
