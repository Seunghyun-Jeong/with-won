package com.withwon.domain.ai;

/** 사전 점검에서 다음으로 못 가게 하는 이유의 코드(reasons[].code) */
public enum PrecheckReason {
    NOT_CONSENTED,
    /** 글자를 읽지 못함이나 지원하지 않는 파일 */
    UNREADABLE,
    /** 올린 종류와 다른 서류로 보임 */
    WRONG_DOCUMENT,
    /** 필수 칸을 읽지 못함 */
    MISSING_FIELDS
}
