package com.withwon.employee.compensation.controller;

import java.math.BigDecimal;
import java.util.List;

public record CalculateCompensationResponse(
        Long calculationId,
        int calculationVersion,
        String policyVersion,
        long eligibleAmount,
        long allocatedRefund,
        long baseAmount,
        BigDecimal rate,
        long compensationAmount,
        List<AccountCalculationResponse> accountCalculations,
        long sourceIncidentVersion,
        Long version
) {
}
