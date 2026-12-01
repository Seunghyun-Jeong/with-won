package com.withwon.employee.review.service;

/** 종류별 검토 서비스의 결과. 응답의 targetId와 reviewStatus가 된다. */
public record ReviewResult(String targetId, String reviewStatus) {
}
