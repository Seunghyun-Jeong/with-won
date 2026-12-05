package com.withwon.integration.ai.dto;

import java.math.BigDecimal;
import java.util.List;

/** 현재 사건과 다른 사건의 유사도 100점과 항목별 내역. total은 세 항목 점수의 합이라 화면에 보이는 항목 점수를 더하면 맞는다. */
public record SimilarScore(int total, Tag tag, Damage damage, Count count) {

    /** 태그 70점. common은 둘 다 가진 코드, onlyCurrent는 현재 사건에만, onlyOther는 비교한 사건에만 있는 코드(코드 순) */
    public record Tag(int score, List<String> common, List<String> onlyCurrent, List<String> onlyOther) {
    }

    /** 피해액 15점 */
    public record Damage(int score, BigDecimal current, BigDecimal other) {
    }

    /** 이체 건수 15점 */
    public record Count(int score, int current, int other) {
    }
}
