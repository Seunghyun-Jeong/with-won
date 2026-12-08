package com.withwon.integration.ai.dto;

import com.withwon.domain.incident.FraudType;

/**
 * 저장된 사건 분류(FRAUD_TYPE analysis_data) 하나. reason은 표시 텍스트(displayText)이고 finding은 저장된 finding JSON 그대로다
 * (요약 문장과 같은 모양이라 화면이 같은 근거 배지를 쓴다. SummaryCheck와 같은 이유로 문자열로 둔다).
 */
public record StoredFraudType(FraudType fraudType, String reason, String finding) {
}
