package com.withwon.domain.transaction;

import java.math.BigDecimal;

public interface IncidentDamageProjection {

    Long getIncidentId();

    BigDecimal getTotalAmount();

    Long getTransactionCount();
}
