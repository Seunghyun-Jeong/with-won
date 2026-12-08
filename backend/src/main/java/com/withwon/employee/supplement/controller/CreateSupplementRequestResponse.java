package com.withwon.employee.supplement.controller;

import java.time.LocalDateTime;
import java.util.List;

public record CreateSupplementRequestResponse(
        Long requestId,
        String status,
        List<AffectedApplicationResponse> affectedApplications,
        LocalDateTime dueDate,
        Long version
) {
}
