package com.withwon.employee.viewgrant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentViewGrant;
import com.withwon.domain.incident.IncidentViewGrantRepository;
import com.withwon.domain.incident.ViewGrantRequestInvalidException;
import com.withwon.employee.viewgrant.dto.ViewGrantRequest;
import com.withwon.employee.viewgrant.dto.ViewGrantResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 다른 직원 담당 사건의 열람 권한 요청. 저장만 하고 승인 시각은 IncidentViewGrant가 요청 5초 뒤로 정한다. */
@Service
public class ViewGrantService {

    private final IncidentRepository incidents;
    private final IncidentViewGrantRepository grants;
    private final ObjectMapper objectMapper;

    public ViewGrantService(IncidentRepository incidents, IncidentViewGrantRepository grants, ObjectMapper objectMapper) {
        this.incidents = incidents;
        this.grants = grants;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ViewGrantResponse request(Long employeeId, Long incidentId, ViewGrantRequest request) {
        Incident incident = incidents.findById(incidentId).orElseThrow(IncidentNotFoundException::new);
        var assigned = incident.getAssignedEmployee();
        if (assigned != null && assigned.getId().equals(employeeId)) {
            throw new ViewGrantRequestInvalidException("내가 담당하는 사건은 열람 권한을 요청할 수 없습니다.");
        }
        if (request.scope() == null || request.scope().isEmpty()) {
            throw new ViewGrantRequestInvalidException("열람할 자료를 하나 이상 골라 주세요.");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new ViewGrantRequestInvalidException("열람 사유를 입력해 주세요.");
        }
        LocalDateTime now = LocalDateTime.now();
        if (request.viewUntil() == null || request.viewUntil().isBefore(LocalDate.from(now))) {
            throw new ViewGrantRequestInvalidException("열람 종료일은 오늘 이후여야 합니다.");
        }
        IncidentViewGrant grant = grants.save(new IncidentViewGrant(
                incidentId, employeeId, scopeJson(request), request.reason().strip(), request.viewUntil(), now));
        return ViewGrantResponse.from(grant);
    }

    private String scopeJson(ViewGrantRequest request) {
        try {
            return objectMapper.writeValueAsString(request.scope());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("열람 자료를 JSON으로 만들 수 없습니다.", exception);
        }
    }
}
