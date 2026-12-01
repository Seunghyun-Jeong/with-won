package com.withwon.integration.ai.dto;

/**
 * LLM 작업이 실패한 이유. 결과 dto가 ai_jobs 저장 코드(JobError)를 알지 않도록 종류만 담고, JobError로 매핑하는 일은 AiJobService가 한다.
 * FORMAT은 재요청해도 응답 형식이 틀린 것, REFUSED는 안전 분류기의 거절, CALL_ERROR는 호출 자체가 예외로 끝난 것이다.
 * retryable은 CALL_ERROR 중 TransientCallException일 때만 true다(형식 오류는 LlmTask가 이미 재요청했고 거절은 같은 텍스트로 다시 해도 같다).
 * message는 ai_jobs.result_data의 error에 들어간다.
 */
public record LlmFailure(Kind kind, String message, boolean retryable) {

    public enum Kind { FORMAT, REFUSED, CALL_ERROR }
}
