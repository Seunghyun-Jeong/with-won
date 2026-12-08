package com.withwon.integration.ai.dto;

/**
 * AI 고르기의 입력 사건 하나. 작업 request_data와 request_key는 이 값들로 만든다(같은 값이면 같은 입력).
 * 요약 결과는 사건의 반영된 요약 버전이고, fraudTypeVersionId는 수법 결과가 없으면 null이다.
 * 현재 사건은 decisionId와 score가 null이다. score는 후보를 추릴 때 코드가 낸 점수라 저장한 목록에 남기려고 같이 굳힌다.
 */
public record SimilarInput(long incidentId, long taggingVersionId, long summaryVersionId, Long fraudTypeVersionId,
        Long decisionId, Integer score) {
}
