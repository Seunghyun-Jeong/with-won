package com.withwon.integration.ai.dto;

/**
 * AI가 댄 근거 하나(finding_evidence 한 행). fragmentId는 보낸 fragment에 없는 ID였으면 null이다.
 * verified는 fragment가 보낸 fragment에 있고 인용문이 그 마스킹된 텍스트에 들어 있을 때만 true다(직원-9).
 * maskedQuote는 LLM이 쓴 그대로(가명 라벨 포함)이고 검증과 태그-거래 연결이 이것을 쓴다.
 * quote는 코드가 가명 라벨을 실제 값으로 연결한 담당자용 인용문이라 화면에 보이는 것은 이것이다.
 */
public record Evidence(Long fragmentId, String quote, String maskedQuote, boolean verified) {
}
