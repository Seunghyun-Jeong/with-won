package com.withwon.employee.compensation.controller;

import java.util.List;

/** eligibleDamageAmount/excludedDamageAmount는 지금까지 쌓인(이번 요청 포함) 점검 결과 전체로 다시 계산한 값이다. */
public record CompensationReviewResponse(
        List<UpdatedCheckItemResponse> updatedItems,
        Long eligibleDamageAmount,
        Long excludedDamageAmount,
        boolean refundResultsCompleted,
        String status,
        Long version
) {
}
