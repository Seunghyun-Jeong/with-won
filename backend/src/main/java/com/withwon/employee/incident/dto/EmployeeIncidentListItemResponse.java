package com.withwon.employee.incident.dto;

import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;

public record EmployeeIncidentListItemResponse(
        Long incidentId,
        String incidentNumber,
        String status,
        LocalDateTime deadline,
        AssignmentResponse assignment,
        String analysisStatus
) {

    // deadline은 Incident에 직접 없는 값이라(보완요청 기한 조회 필요) 호출 쪽에서 계산해 넘긴다.
    // analysisStatus는 아직 AiJob 도메인이 없어 고정 null.
    public static EmployeeIncidentListItemResponse from(Incident incident, LocalDateTime deadline) {
        return new EmployeeIncidentListItemResponse(
                incident.getId(),
                incident.getIncidentNumber(),
                incident.getStatus(),
                deadline,
                AssignmentResponse.from(incident),
                null);
    }
}
