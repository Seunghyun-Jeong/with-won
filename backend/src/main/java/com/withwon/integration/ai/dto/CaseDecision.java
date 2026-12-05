package com.withwon.integration.ai.dto;

import java.math.BigDecimal;

/**
 * 다른 사건의 자율배상 결정. 추천 비율이 아니라 "참고 사례의 결정"이다.
 * 승인이면 rate(%)와 amount(배상금), 반려이면 rejectKind이고 rate, amount는 null이다(반려 사건의 rate 0은 비율이 아니다).
 * rejectKind는 계산 기록(calculation_data)에 종류가 없는 반려이면 null이다.
 */
public record CaseDecision(Kind kind, BigDecimal rate, BigDecimal amount, RejectKind rejectKind) {

    public enum Kind { APPROVED, REJECTED }

    /** 반려 종류: 제외 사유가 있음, 중과실 */
    public enum RejectKind { EXCLUDED, GROSS_NEGLIGENCE }
}
