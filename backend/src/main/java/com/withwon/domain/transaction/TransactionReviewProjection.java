package com.withwon.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface TransactionReviewProjection {

    Long getTransactionId();

    BigDecimal getAmount();

    LocalDateTime getOccurredAt();

    String getCounterpartyBank();

    String getCounterpartyAccount();

    /** 이 사건의 incident_transactions.review_status. 행이 없으면 null. */
    String getReviewStatus();

    /** 다른 사건이 이 거래를 잡고 있으면 1. */
    Number getReservedByOtherIncident();
}
