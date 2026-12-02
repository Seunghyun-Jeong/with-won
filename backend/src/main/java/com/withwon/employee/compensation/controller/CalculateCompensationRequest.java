package com.withwon.employee.compensation.controller;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record CalculateCompensationRequest(
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal rate,
        @NotNull Long version
) {
}
