package com.withwon.employee.review.controller;

import com.withwon.domain.review.ReviewType;

/** 검토 저장 응답(EMP-09). targetId는 불일치 id가 "123-0" 모양이라 문자열이고, version은 올린 뒤의 사건 버전이다. */
public record ReviewActionResponse(ReviewType reviewType, String targetId, String reviewStatus, Long version) {
}
