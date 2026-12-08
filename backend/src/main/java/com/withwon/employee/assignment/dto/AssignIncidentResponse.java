package com.withwon.employee.assignment.dto;

import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;

public record AssignIncidentResponse(
        Long assignedEmployeeId,
        LocalDateTime assignedAt,
        String incidentStatus,
        Long version
) {

    public static AssignIncidentResponse from(Incident incident) {
        return new AssignIncidentResponse(
                incident.getAssignedEmployee().getId(),
                incident.getAssignedAt(),
                incident.getStatus(),
                incident.getVersion());
    }
}
