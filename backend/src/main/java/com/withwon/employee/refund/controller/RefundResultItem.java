package com.withwon.employee.refund.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 사기 계좌 하나의 모의 환급 결과(EMP-27). 0원도 등록 대상이라 refundAmount는 음수만 막는다. */
public record RefundResultItem(
        @NotBlank String fraudBankCode,
        @NotBlank String fraudAccountNumber,
        @NotNull @PositiveOrZero BigDecimal refundAmount,
        @NotNull LocalDate noticeDate
) {
}
