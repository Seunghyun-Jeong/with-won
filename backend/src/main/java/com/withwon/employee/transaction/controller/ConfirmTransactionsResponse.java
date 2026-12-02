package com.withwon.employee.transaction.controller;

import java.math.BigDecimal;
import java.util.List;

public record ConfirmTransactionsResponse(
        List<ConfirmedTransactionResponse> confirmedTransactions,
        BigDecimal confirmedDamageAmount,
        Long version
) {
}
