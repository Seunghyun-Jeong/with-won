package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * LLM이 근거와 함께 쓴 텍스트 한 건(finding 한 행). 요약 문장(SUMMARY), 확인 필요 항목(CHECK, 직원-16),
 * 제외 사유 신호(SIGNAL, 직원-35), 과실 행위(BEHAVIOR, 직원-36), 서류 점검 보완 이유(DOC_CHECK, 직원-24)와 타임라인 항목이
 * 같은 검증(LlmTask.Run.check)을 쓴다(타임라인은 TimelineEvent의 필드로 풀어 담는다).
 * text는 LLM이 쓴 그대로(가명 라벨 포함, finding.value로 저장하고 바꾸지 않음), displayText는 코드가 가명 라벨을 실제 값으로 연결한 담당자용 텍스트다.
 * 근거 인용문도 같아서 evidence의 maskedQuote가 LLM이 쓴 그대로, quote가 실제 값으로 연결한 것이다.
 * unknownLabels는 보낸 텍스트에 없어 매핑하지 못한 가명 라벨, unverifiedAmounts는 확인된 근거에 같은 값이 없는 금액 표현이다.
 * 근거가 모두 맞아도 둘 중 하나가 있으면 NEEDS_CHECK다.
 */
public record FindingText(String text, String displayText, EvidenceStatus status, List<Evidence> evidence,
        List<String> unknownLabels, List<String> unverifiedAmounts) {
}
