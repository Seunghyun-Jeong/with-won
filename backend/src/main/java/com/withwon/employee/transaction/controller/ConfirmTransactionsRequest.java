package com.withwon.employee.transaction.controller;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ConfirmTransactionsRequest(
        @NotEmpty List<Long> transactionIds,
        String reason,
        @NotNull Long version
) {
}
