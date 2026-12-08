package com.withwon.integration.ai.dto;

import com.withwon.domain.incident.FraudType;
import java.math.BigDecimal;
import java.util.List;

/** 현재 사건과 다른 사건의 유사도 100점과 항목별 내역. total은 네 항목 점수의 합이라 화면에 보이는 항목 점수를 더하면 맞는다. */
public record SimilarScore(int total, CodeSet items, CodeSet tag, Fraud fraud, Damage damage) {

    /** 코드 집합 점수(판정 40점, 태그 30점). common은 둘 다 가진 코드, onlyCurrent는 현재 사건에만, onlyOther는 비교한 사건에만 있는 코드(코드 순) */
    public record CodeSet(int score, List<String> common, List<String> onlyCurrent, List<String> onlyOther) {
    }

    /** 수법 20점. 한쪽이라도 모르면(null) 0점이다. */
    public record Fraud(int score, FraudType current, FraudType other) {
    }

    /** 피해액 10점 */
    public record Damage(int score, BigDecimal current, BigDecimal other) {
    }
}
