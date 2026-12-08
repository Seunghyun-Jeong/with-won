package com.withwon.employee.compensation.controller;

/**
 * 사기이용계좌 하나의 산정 과정(직원-38). damageAmount는 그 계좌로 간 피해 거래 합, targetAmount는 그중 제외되지 않은(EMP-29) 대상 거래 합,
 * refundAmount는 그 계좌에 등록된 환급금(직원-37)이다.
 */
public record AccountCalculationResponse(
        String fraudBankCode,
        String fraudAccountNumber,
        long damageAmount,
        long targetAmount,
        long refundAmount,
        long allocatedRefund,
        long baseAmount
) {
}
