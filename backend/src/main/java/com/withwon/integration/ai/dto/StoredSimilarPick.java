package com.withwon.integration.ai.dto;

/**
 * 저장된 AI 고르기 결과(SIMILAR analysis_data)에서 고른 사례 하나. decisionId는 요청 때 굳힌 입력의 후보 결정 id라 결정 값은 이것으로 DB에서 읽는다.
 * reason과 differences는 저장된 finding JSON 그대로이다(요약 문장과 같은 모양이라 화면이 같은 근거 배지를 쓴다. StoredFraudType과 같은 이유로 문자열로 둔다).
 */
public record StoredSimilarPick(int caseNo, long incidentId, long decisionId, boolean contrast, String reason, String differences) {
}
