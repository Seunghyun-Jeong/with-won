package com.withwon.domain.ai;

/** 사전 점검에서 다음으로 못 가게 하는 이유의 코드(reasons[].code) */
public enum PrecheckReason {
    NOT_CONSENTED,
    /** 글자를 읽지 못함이나 지원하지 않는 파일 */
    UNREADABLE,
    /** 올린 종류와 다른 서류로 보임 */
    WRONG_DOCUMENT,
    /** 고객이 확인한 값으로도 고객 정보나 고른 거래와 다름. 상태는 그대로 두고 값을 고쳐 다시 확인하게 한다. */
    CONFIRMED_MISMATCH
}
