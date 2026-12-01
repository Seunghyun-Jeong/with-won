package com.withwon.employee.incident.dto;

import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;

// EMP-02 최상위 응답. employeeProfile/통계는 요청 필터와 무관하게 전체 접수 사건 기준으로 채운다.
// content는 Service에서 incident별 deadline 조회까지 끝낸 뒤 넘겨받는다(Response는 DB를 보지 않는다).
public record EmployeeIncidentListResponse(
        EmployeeProfileResponse employeeProfile,
        Map<String, Long> countsByStatus,
        long urgentCount,
        long unassignedCount,
        List<EmployeeIncidentListItemResponse> content,
        PaginationResponse pagination
) {

    public static EmployeeIncidentListResponse of(
            Employee requester,
            List<IncidentRepository.StatusCount> statusCounts,
            long urgentCount,
            long unassignedCount,
            List<EmployeeIncidentListItemResponse> content,
            Page<?> page) {
        Map<String, Long> countsByStatus = statusCounts.stream()
                .collect(java.util.stream.Collectors.toMap(
                        IncidentRepository.StatusCount::getStatus,
                        IncidentRepository.StatusCount::getCount));
        return new EmployeeIncidentListResponse(
                EmployeeProfileResponse.from(requester),
                countsByStatus,
                urgentCount,
                unassignedCount,
                content,
                PaginationResponse.from(page));
    }
}
