package com.withwon.employee.incident.dto;

import com.withwon.domain.transaction.OutgoingTransactionProjection;
import java.math.BigDecimal;
import java.util.List;

// 신청 피해액은 피해자가 고른 출금 거래, 확정 피해액은 직원이 확정한 거래 기준이다. 거래가 없으면 0원 0건.
public record DamageSummaryResponse(
        BigDecimal claimedAmount,
        int claimedCount,
        BigDecimal confirmedAmount,
        int confirmedCount
) {
    public static DamageSummaryResponse from(List<OutgoingTransactionProjection> selected,
                                             List<OutgoingTransactionProjection> confirmed) {
        return new DamageSummaryResponse(sum(selected), selected.size(), sum(confirmed), confirmed.size());
    }

    private static BigDecimal sum(List<OutgoingTransactionProjection> rows) {
        return rows.stream().map(OutgoingTransactionProjection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
