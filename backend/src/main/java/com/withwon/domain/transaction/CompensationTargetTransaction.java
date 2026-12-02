package com.withwon.domain.transaction;

import java.math.BigDecimal;

/** EMP-29 점검 결과 적용 대상 거래 한 건(incident_transactions.id + 금액). */
public interface CompensationTargetTransaction {

    Long getIncidentTransactionId();

    Long getTransactionId();

    BigDecimal getAmount();
}
