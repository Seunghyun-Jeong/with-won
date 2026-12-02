package com.withwon.domain.ai;

/** 사전 점검의 안내 코드(notices[].code). 막지 않고 알리기만 한다. */
public enum PrecheckNotice {
    /** 장애로 자동 점검을 하지 못함 */
    AUTO_CHECK_UNAVAILABLE,
    NAME_MISMATCH,
    VICTIM_ACCOUNT_MISMATCH,
    /** 서류의 받는 계좌가 고른 거래에 없음 */
    TRANSFER_ACCOUNT_MISMATCH,
    /** 고른 거래의 받는 계좌가 서류에 없음 */
    TRANSFER_NOT_IN_DOCUMENT,
    TRANSFER_BANK_MISMATCH,
    TRANSFER_AMOUNT_MISMATCH,
    TRANSFER_TIME_MISMATCH,
    DAMAGE_AMOUNT_MISMATCH
}
