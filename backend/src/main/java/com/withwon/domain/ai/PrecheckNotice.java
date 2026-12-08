package com.withwon.domain.ai;

/** 사전 점검의 안내 코드(notices[].code). 막지 않고 알리기만 한다. */
public enum PrecheckNotice {
    /** 장애로 자동 점검을 하지 못함 */
    AUTO_CHECK_UNAVAILABLE,
    NAME_MISMATCH,
    VICTIM_ACCOUNT_MISMATCH,
    /** 고른 거래와 서류의 이체 내역(받는 계좌, 은행, 금액, 시각, 피해금액)이 맞지 않음 */
    TRANSACTION_MISMATCH
}
