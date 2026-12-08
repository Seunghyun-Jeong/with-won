package com.withwon.employee.result.controller;

public record ApplicationProgressResponse(
        String applicationStatus, String incidentStatus, Long depositTransactionId, Long version
) {
}
