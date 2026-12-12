package com.withwon.employee.viewgrant.dto;

import com.withwon.domain.incident.IncidentViewGrant;

import java.time.LocalDate;
import java.time.LocalDateTime;

// requestedAt은 화면이 서버와 시계가 달라도 "승인까지 걸리는 시간"(approvedAt - requestedAt)만큼 기다리게 하려고 같이 준다.
public record ViewGrantResponse(Long grantId, LocalDateTime requestedAt, LocalDateTime approvedAt, LocalDate viewUntil) {

    public static ViewGrantResponse from(IncidentViewGrant grant) {
        return new ViewGrantResponse(grant.getId(), grant.getRequestedAt(), grant.getApprovedAt(), grant.getViewUntil());
    }
}
