package com.withwon.employee.review.controller;

/** 신청서 검토 확정 응답(EMP-15). formReviewStatus는 확정된 제출본의 versionType("CONFIRMED")이고, version은 올린 뒤의 사건 버전이다. */
public record ConfirmApplicationResponse(Long confirmedFormVersionId, String formReviewStatus, Long version) {
}
