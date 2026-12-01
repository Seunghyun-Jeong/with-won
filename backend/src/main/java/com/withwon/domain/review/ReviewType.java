package com.withwon.domain.review;

/**
 * 검토 저장 요청(EMP-09)의 reviewType. application_reviews.review_type에는 CLASSIFICATION, DISCREPANCY만 이 이름으로 쌓인다.
 * 신청서 검토(EMP-15)가 같은 표에 다른 값을 쓸 수 있어 이 목록이 그 컬럼의 전체 값은 아니다.
 */
public enum ReviewType {
    AI_CHANGE, TIMELINE, CLASSIFICATION, DISCREPANCY
}
