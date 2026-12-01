package com.withwon.domain.ai;

/**
 * ai_jobs.masking_status. READ는 추출한 fragment 중 마스킹에 실패한 것이 없으면 DONE, 일부면 PARTIAL, 전부면 FAILED.
 * TIMELINE은 마스킹 실패로 입력에서 빠진 fragment가 있으면 PARTIAL, 없으면 DONE이다.
 */
public enum MaskingStatus {
    PENDING, DONE, PARTIAL, FAILED
}
