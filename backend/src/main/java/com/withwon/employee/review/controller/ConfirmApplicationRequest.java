package com.withwon.employee.review.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 신청서 검토 확정 요청(EMP-15). formVersionId는 확정할 제출본, version은 사건 버전(낙관적 락 비교용). */
public record ConfirmApplicationRequest(
        @NotNull Long formVersionId,
        @NotBlank String reason,
        @NotNull Long version
) {
}
