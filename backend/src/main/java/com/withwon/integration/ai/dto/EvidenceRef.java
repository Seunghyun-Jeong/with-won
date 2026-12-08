package com.withwon.integration.ai.dto;

/**
 * 저장된 근거 하나(분석 결과 JSON의 evidence 항목). fragment를 (서류 버전, seq)로 가리키고, 담당자 화면이 이것으로 원본 줄(bbox)을 찾는다.
 * AI가 만든 근거는 quote(담당자용, 가명 라벨을 실제 값으로 바꾼 인용문), maskedQuote(LLM이 쓴 그대로)와 verified(보낸 글에서 찾았는지)를 채우고, 담당자가 댄 근거(EMP-09)는 quote와 maskedQuote가 null이고 서버가 서류 줄이 있는지 확인했으므로 verified가 true이다.
 * 범위 밖이거나 null인 fragment 번호의 AI 근거는 서류 버전과 seq가 null이다.
 */
public record EvidenceRef(Long evidenceVersionId, Integer seq, String quote, String maskedQuote, boolean verified) {
}
