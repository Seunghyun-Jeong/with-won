package com.withwon.employee.amendment.controller;

import com.withwon.domain.application.Application;

public record AmendmentApplicationResponse(Long applicationId, String status) {

    public static AmendmentApplicationResponse from(Application application) {
        return new AmendmentApplicationResponse(application.getId(), application.getStatus());
    }
}
