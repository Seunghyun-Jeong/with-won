package com.withwon.employee.incident.dto;

import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;

// "미배정 최소 정보" 요구사항(직원-14): 미배정 사건은 담당자 정보를 전혀 노출하지 않고 전부 null로 내려준다.
public record AssignmentResponse(
        Long assignedEmployeeId,
        String assignedEmployeeName,
        LocalDateTime assignedAt
) {

    public static AssignmentResponse from(Incident incident) {
        if (incident.getAssignedEmployee() == null) {
            return new AssignmentResponse(null, null, null);
        }
        return new AssignmentResponse(
                incident.getAssignedEmployee().getId(),
                incident.getAssignedEmployee().getName(),
                incident.getAssignedAt());
    }
}
