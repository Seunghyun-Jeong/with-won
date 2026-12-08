package com.withwon.employee.result.controller;

public record DecisionRevisionResponse(Long newDecisionId, int decisionVersion, String status, Long version) {
}
