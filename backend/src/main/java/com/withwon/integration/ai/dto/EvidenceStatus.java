package com.withwon.integration.ai.dto;

/** finding.evidence_status. 확률이 아니라 근거 검증 결과다(직원-18). */
public enum EvidenceStatus {
    /** 근거가 모두 확인됨 */
    VERIFIED,
    /** 일부 근거만 확인되거나, 매핑 테이블로 매핑하지 못한 가명 라벨이 있음 */
    NEEDS_CHECK,
    /** 확인된 근거가 하나도 없음 */
    NO_EVIDENCE
}
