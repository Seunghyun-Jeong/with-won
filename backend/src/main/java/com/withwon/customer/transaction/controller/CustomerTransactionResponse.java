package com.withwon.customer.transaction.controller;

import com.withwon.domain.transaction.TransactionSearchProjection;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CustomerTransactionResponse(
        Long transactionId,
        BigDecimal amount,
        LocalDateTime transactedAt,
        String maskedRecipient,
        boolean selectable,
        Long accountId,
        String counterpartyBank) {

    public static CustomerTransactionResponse from(TransactionSearchProjection projection) {
        Number selectable = projection.getSelectable();
        return new CustomerTransactionResponse(
                projection.getTransactionId(),
                projection.getAmount(),
                projection.getTransactedAt(),
                projection.getMaskedRecipient(),
                selectable != null && selectable.intValue() == 1, projection.getAccountId(), projection.getCounterpartyBank());
    }
}
