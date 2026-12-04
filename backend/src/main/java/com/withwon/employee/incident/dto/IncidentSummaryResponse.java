package com.withwon.employee.incident.dto;

import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;

// 담당자든 아니든 누구나 볼 수 있는 최소 정보(직원-14 "미배정 사건 원본 비공개").
public record IncidentSummaryResponse(
        Long incidentId,
        String incidentNumber,
        String status,
        LocalDateTime submittedAt,
        LocalDateTime closedAt
) {

    public static IncidentSummaryResponse from(Incident incident) {
        return new IncidentSummaryResponse(
                incident.getId(), incident.getIncidentNumber(), incident.getStatus(), incident.getSubmittedAt(),
                incident.getClosedAt());
    }
}
