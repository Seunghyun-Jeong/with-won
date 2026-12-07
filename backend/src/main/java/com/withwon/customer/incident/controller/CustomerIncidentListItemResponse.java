package com.withwon.customer.incident.controller;

import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;
import java.util.Map;

public record CustomerIncidentListItemResponse(
        Long incidentId,
        String incidentNumber,
        String incidentStatus,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime submittedAt,
        Map<String, String> applicationStatuses
) {

    public static CustomerIncidentListItemResponse from(Incident incident) {
        return from(incident, Map.of());
    }

    public static CustomerIncidentListItemResponse from(Incident incident, Map<String, String> applicationStatuses) {
        return new CustomerIncidentListItemResponse(
                incident.getId(),
                incident.getIncidentNumber(),
                incident.getStatus(),
                incident.getVersion(),
                incident.getCreatedAt(),
                incident.getSubmittedAt(),
                applicationStatuses);
    }
}
