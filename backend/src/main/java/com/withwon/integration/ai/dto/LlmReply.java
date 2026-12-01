package com.withwon.integration.ai.dto;

/** LLM 응답 한 번. model은 실제로 응답한 모델이다(거절 뒤 fallback 모델이 응답할 수 있어 호출한 모델과 다를 수 있음, ai_call_log.model). */
public record LlmReply(String text, String model) {
}
