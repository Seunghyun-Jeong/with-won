package com.withwon.employee.incident.dto;

// 직원-14: 담당 직원만 수정/승인하고, 열람 권한이 있는 직원은 읽기만 하며, 그 밖의 비담당은 최소 정보만 본다.
public record PermissionsResponse(
        boolean assignedToMe,
        boolean canView,
        boolean canEdit,
        boolean canApprove
) {

    public static PermissionsResponse assigned() {
        return new PermissionsResponse(true, true, true, true);
    }

    public static PermissionsResponse viewer() {
        return new PermissionsResponse(false, true, false, false);
    }

    public static PermissionsResponse notAssigned() {
        return new PermissionsResponse(false, false, false, false);
    }
}
