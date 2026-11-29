package com.withwon.integration.ai.dto;

/**
 * AI가 댄 근거 하나(finding_evidence 한 행). fragmentId는 보낸 fragment에 없는 ID였으면 null이다.
 * verified는 fragment가 보낸 fragment에 있고 인용문이 그 마스킹된 텍스트에 들어 있을 때만 true다(직원-9).
 */
public record Evidence(Long fragmentId, String quote, boolean verified) {
}
