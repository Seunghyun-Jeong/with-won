package com.withwon.integration.ai.dto;

/**
 * AI 비교 설명의 입력 사건 하나. 작업 request_data와 request_key는 이 id들로 만든다(같은 id면 같은 입력).
 * 현재 사건은 decisionId가 null이다. 요약 결과는 사건의 반영된 요약 버전이다.
 */
public record SimilarInput(long incidentId, long taggingVersionId, long summaryVersionId, Long decisionId) {
}
