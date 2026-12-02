package com.withwon.employee.incident.dto;

import com.withwon.domain.refund.RefundResultRecord;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RefundResultSummaryResponse(
        String fraudBankCode,
        String fraudAccountNumber,
        BigDecimal refundAmount,
        LocalDate noticeDate,
        Integer versionNo
) {

    public static RefundResultSummaryResponse from(RefundResultRecord record) {
        return new RefundResultSummaryResponse(
                record.getFraudBankCode(), record.getFraudAccountNumber(),
                record.getRefundAmount(), record.getNoticeDate(), record.getVersionNo());
    }
}
