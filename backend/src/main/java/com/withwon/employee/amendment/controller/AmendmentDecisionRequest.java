package com.withwon.employee.amendment.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 변경 요청 승인·반려(EMP-25). decisionType은 APPROVE/REJECT, version은 사건 버전(낙관적 락 비교용). */
public record AmendmentDecisionRequest(
        @NotBlank String decisionType,
        @NotBlank String reason,
        @NotNull Long version
) {
}
