package com.withwon.integration.ai.dto;

import java.time.Instant;

/**
 * LLM 호출 한 번(ai_call_log 한 행). at은 호출한 시각이고, input은 보낸 마스킹된 텍스트이고, 프롬프트는 promptVersion으로 안다(직원-10).
 * model은 실제로 응답한 모델이고, 거절이나 호출 오류로 응답이 없으면 model과 output이 null이다.
 */
public record LlmCall(Instant at, String provider, String model, String promptVersion, String input, String output) {
}
