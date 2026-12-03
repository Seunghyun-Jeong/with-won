package com.withwon.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface TransactionSearchProjection {

    Long getTransactionId();

    BigDecimal getAmount();

    LocalDateTime getTransactedAt();

    String getMaskedRecipient();

    // MySQL 네이티브 쿼리의 CASE ... THEN TRUE ELSE FALSE는 정수(1, 0)로 와서 Boolean으로 받으면 변환에 실패한다.
    Number getSelectable();
}
