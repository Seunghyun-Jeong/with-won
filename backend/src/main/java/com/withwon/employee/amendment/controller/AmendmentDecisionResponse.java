package com.withwon.employee.amendment.controller;

import java.util.List;

public record AmendmentDecisionResponse(
        Long requestId,
        String status,
        List<AmendmentApplicationResponse> applications,
        Long version
) {
}
