package com.withwon.employee.incident.dto;

import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.application.Application;
import com.withwon.domain.incident.FraudType;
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
        FraudType fraudType,
        BigDecimal damageAmount,
        List<ApplicationStatus> applications,
        // 목록은 미배정 사건에도 보이므로 첫 글자만 남긴 이름만 준다(직원-14 최소 정보, 직원-46).
        String customerMaskedName
) {
    static String maskName(String name) {
        if (name == null || name.isBlank()) return null;
        String trimmed = name.strip();
        int first = trimmed.offsetByCodePoints(0, 1);
        int rest = Math.max(trimmed.codePointCount(first, trimmed.length()), 1);
        return trimmed.substring(0, first) + "○".repeat(rest);
    }


    public record ApplicationStatus(String applicationType, String status) {

        static ApplicationStatus from(Application application) {
            return new ApplicationStatus(application.getApplicationType(), application.getStatus());
        }
    }

    // analysisStatus, fraudType, damageAmount, applications는 Incident에 직접 없는 값이라 호출 쪽이 사건 목록 단위로
    // 한 번에 조회해 건별로 넘긴다(건마다 조회하면 N+1). damageAmount는 고른 거래가 없으면 null이다.
    public static EmployeeIncidentListItemResponse from(Incident incident, LocalDateTime deadline,
                                                        AnalysisStatus analysisStatus, FraudType fraudType, BigDecimal damageAmount,
                                                        List<Application> applications) {
        return new EmployeeIncidentListItemResponse(
                incident.getId(),
                incident.getIncidentNumber(),
                incident.getStatus(),
                deadline,
                AssignmentResponse.from(incident),
                analysisStatus,
                incident.getSubmittedAt(),
                fraudType,
                damageAmount,
                applications.stream().map(ApplicationStatus::from).toList(),
                incident.getCustomer() == null ? null : maskName(incident.getCustomer().getName()));
    }
}
