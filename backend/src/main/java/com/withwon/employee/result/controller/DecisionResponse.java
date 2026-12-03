package com.withwon.employee.result.controller;

public record DecisionResponse(
        Long decisionId,
        String applicationStatus,
        Long compensationAmount,
        Long depositTransactionId,
        String incidentStatus,
        Long version
) {
}
