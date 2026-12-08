package com.withwon.employee.transaction.controller;

import com.withwon.domain.transaction.OutgoingTransactionProjection;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ConfirmedTransactionResponse(
        Long transactionId,
        BigDecimal amount,
        LocalDateTime occurredAt,
        String counterpartyBank,
        String counterpartyAccount
) {

    public static ConfirmedTransactionResponse from(OutgoingTransactionProjection row) {
        return new ConfirmedTransactionResponse(
                row.getTransactionId(), row.getAmount(), row.getOccurredAt(),
                row.getCounterpartyBank(), row.getCounterpartyAccount());
    }
}
