package com.withwon.customer.incident.controller;

import com.withwon.domain.application.Application;

import java.time.LocalDateTime;

public record CustomerIncidentResultResponse(
        Long applicationId,
        String applicationType,
        String status,
        LocalDateTime submittedAt,
        LocalDateTime closedAt
) {

    public static CustomerIncidentResultResponse from(Application application) {
        return new CustomerIncidentResultResponse(
                application.getId(),
                application.getApplicationType(),
                application.getStatus(),
                application.getSubmittedAt(),
                application.getClosedAt());
    }
}
