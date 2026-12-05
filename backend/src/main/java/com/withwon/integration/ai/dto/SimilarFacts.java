package com.withwon.integration.ai.dto;

import java.math.BigDecimal;
import java.util.Set;

/** 사건 유사도 점수에 쓰는 사건의 값. tagCodes는 태깅 결과의 서로 다른 점검 항목 코드, damage는 피해 거래 금액 합, txCount는 피해 거래 수다. */
public record SimilarFacts(Set<String> tagCodes, BigDecimal damage, int txCount) {
}
