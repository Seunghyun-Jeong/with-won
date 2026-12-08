package com.withwon.domain.transaction;

import java.math.BigDecimal;

/** EMP-29/31 점검·산정 대상 거래 한 건(incident_transactions.id + 금액 + 받는 계좌). */
public interface CompensationTargetTransaction {

    Long getIncidentTransactionId();

    Long getTransactionId();

    BigDecimal getAmount();

    String getCounterpartyBank();

    String getCounterpartyAccount();
}
