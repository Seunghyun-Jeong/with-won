package com.withwon.employee.supplement.controller;

import com.withwon.domain.application.Application;

public record AffectedApplicationResponse(
        Long applicationId,
        String applicationType,
        String status
) {

    public static AffectedApplicationResponse from(Application application) {
        return new AffectedApplicationResponse(
                application.getId(), application.getApplicationType(), application.getStatus());
    }
}
