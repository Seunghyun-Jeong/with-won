package com.withwon.employee.incident.dto;

// 직원-14: 담당 직원만 수정/승인하고, 비담당은 조회(그것도 최소 정보)만 가능.
public record PermissionsResponse(
        boolean assignedToMe,
        boolean canEdit,
        boolean canApprove
) {

    public static PermissionsResponse assigned() {
        return new PermissionsResponse(true, true, true);
    }

    public static PermissionsResponse notAssigned() {
        return new PermissionsResponse(false, false, false);
    }
}
