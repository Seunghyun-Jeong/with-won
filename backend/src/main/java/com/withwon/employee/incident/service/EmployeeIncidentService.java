package com.withwon.employee.incident.service;

import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.employee.incident.dto.EmployeeIncidentListItemResponse;
import com.withwon.employee.incident.dto.EmployeeIncidentListResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class EmployeeIncidentService {

    // "임박" 기준: 명세서에 수치가 없어 협의로 정한 값(직원-3/30 문서 정리 시 합의).
    private static final long URGENT_WINDOW_HOURS = 24;

    private final EmployeeRepository employeeRepository;
    private final IncidentRepository incidentRepository;
    private final SupplementRequestRepository supplementRequestRepository;

    public EmployeeIncidentService(EmployeeRepository employeeRepository,
                                   IncidentRepository incidentRepository,
                                   SupplementRequestRepository supplementRequestRepository) {
        this.employeeRepository = employeeRepository;
        this.incidentRepository = incidentRepository;
        this.supplementRequestRepository = supplementRequestRepository;
    }

    public EmployeeIncidentListResponse search(
            Long requesterEmployeeId,
            String keyword,
            String status,
            String applicationType,
            String assignmentStatus,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable) {
        Employee requester = employeeRepository.findById(requesterEmployeeId)
                .orElseThrow(() -> new IllegalStateException("Authenticated employee not found."));

        Page<Incident> page = incidentRepository.search(
                blankToNull(keyword), blankToNull(status), blankToNull(applicationType),
                toAssignedFlag(assignmentStatus), startDate, endDate, pageable);

        // deadline은 Incident에 없는 값이라 건별로 보완요청 기한을 조회해 채운다(현재는 N+1,
        // 페이지 크기가 작아 당장은 괜찮지만 느려지면 배치 조회로 바꿀 것).
        List<EmployeeIncidentListItemResponse> content = page.getContent().stream()
                .map(incident -> EmployeeIncidentListItemResponse.from(
                        incident, supplementRequestRepository.findEarliestPendingDueAt(incident.getId())))
                .toList();

        LocalDateTime urgentThreshold = LocalDateTime.now().plusHours(URGENT_WINDOW_HOURS);
        return EmployeeIncidentListResponse.of(
                requester,
                incidentRepository.countGroupedByStatus(),
                incidentRepository.countUrgent(urgentThreshold),
                incidentRepository.countByStatusNotAndAssignedEmployeeIsNull("DRAFT"),
                content,
                page);
    }

    private Boolean toAssignedFlag(String assignmentStatus) {
        if (assignmentStatus == null || assignmentStatus.isBlank()) {
            return null;
        }
        return switch (assignmentStatus) {
            case "ASSIGNED" -> Boolean.TRUE;
            case "UNASSIGNED" -> Boolean.FALSE;
            default -> throw new IllegalArgumentException(
                    "assignmentStatus must be ASSIGNED or UNASSIGNED.");
        };
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
