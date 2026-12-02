package com.withwon.employee.refund.controller;

public record RegisterRefundResultsResponse(
        int registeredCount,
        int requiredCount,
        boolean completed,
        String compensationStatus,
        Long version
) {
}
