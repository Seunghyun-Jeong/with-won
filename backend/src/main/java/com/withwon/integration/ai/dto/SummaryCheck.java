package com.withwon.integration.ai.dto;

/**
 * 요약 결과(SUMMARY analysis_data)의 확인 필요 항목(checks[]) 하나. 담당자가 확인하는 불일치(직원-26)의 AI 쪽 값이다.
 * evidence는 저장된 근거 JSON 배열 그대로이다.
 */
public record SummaryCheck(String displayText, String status, String evidence) {
}
