package com.withwon.integration.ai.dto;

import com.withwon.domain.incident.FraudType;
import java.math.BigDecimal;
import java.util.Set;

/**
 * 사건 유사도 점수에 쓰는 사건의 값. itemCodes는 판정이 해당(APPLIES)인 과실, 제외 사유 항목 코드, tagCodes는 태깅 결과의 서로 다른 점검 항목 코드,
 * fraudType은 사건 분류의 수법(결과가 없으면 null), damage는 피해 거래 금액 합이다.
 */
public record SimilarFacts(Set<String> itemCodes, Set<String> tagCodes, FraudType fraudType, BigDecimal damage) {
}
