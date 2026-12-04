package com.withwon.employee.incident.dto;

import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.application.Application;
import com.withwon.domain.incident.Incident;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record EmployeeIncidentListItemResponse(
        Long incidentId,
        String incidentNumber,
        String status,
        LocalDateTime deadline,
        AssignmentResponse assignment,
        AnalysisStatus analysisStatus,
        LocalDateTime submittedAt,
        BigDecimal damageAmount,
        List<ApplicationStatus> applications
) {

    public record ApplicationStatus(String applicationType, String status) {

        static ApplicationStatus from(Application application) {
            return new ApplicationStatus(application.getApplicationType(), application.getStatus());
        }
    }

    // deadline, analysisStatus, damageAmount, applications는 Incident에 직접 없는 값이라 호출 쪽이 사건 목록 단위로
    // 한 번에 조회해 건별로 넘긴다(건마다 조회하면 N+1). damageAmount는 고른 거래가 없으면 null이다.
    public static EmployeeIncidentListItemResponse from(Incident incident, LocalDateTime deadline,
                                                        AnalysisStatus analysisStatus, BigDecimal damageAmount,
                                                        List<Application> applications) {
        return new EmployeeIncidentListItemResponse(
                incident.getId(),
                incident.getIncidentNumber(),
                incident.getStatus(),
                deadline,
                AssignmentResponse.from(incident),
                analysisStatus,
                incident.getSubmittedAt(),
                damageAmount,
                applications.stream().map(ApplicationStatus::from).toList());
    }
}
