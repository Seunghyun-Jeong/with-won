package com.withwon.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** EMP-28 자율배상 판정(CompJudgeService.CaseTx) 입력용. channel/counterpartyType까지 필요해 다른 거래 조회와 컬럼이 다르다. */
public interface CompensationTransactionProjection {

    Long getIncidentTransactionId();

    Long getTransactionId();

    BigDecimal getAmount();

    LocalDateTime getOccurredAt();

    String getCounterpartyAccount();

    String getChannel();

    String getCounterpartyType();
}
