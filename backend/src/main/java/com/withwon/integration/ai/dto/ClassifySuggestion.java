package com.withwon.integration.ai.dto;

/**
 * 저장된 분류 제안(CLASSIFY analysis_data) 하나. reason은 표시 텍스트(displayText), status는 근거 검증 상태이고,
 * evidence는 저장된 근거 JSON 배열 그대로다(SummaryCheck와 같은 이유).
 */
public record ClassifySuggestion(String documentType, String reason, String status, String evidence) {
}
