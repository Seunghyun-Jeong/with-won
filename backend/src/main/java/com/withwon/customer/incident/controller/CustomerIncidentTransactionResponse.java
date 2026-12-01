package com.withwon.customer.incident.controller;

import com.withwon.domain.incident.IncidentTransaction;

public record CustomerIncidentTransactionResponse(
        Long incidentTransactionId,
        Long transactionId,
        boolean refundTarget,
        boolean compensationTarget,
        String reviewStatus
) {

    public static CustomerIncidentTransactionResponse from(IncidentTransaction transaction) {
        return new CustomerIncidentTransactionResponse(
                transaction.getId(),
                transaction.getTransaction().getId(),
                transaction.isRefundTarget(),
                transaction.isCompensationTarget(),
                transaction.getReviewStatus());
    }
}
