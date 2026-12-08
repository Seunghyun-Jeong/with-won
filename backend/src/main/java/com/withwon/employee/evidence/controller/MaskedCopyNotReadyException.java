package com.withwon.employee.evidence.controller;

/** 개인정보를 가린 사본이 아직 없다(409). 화면이 MASKED_COPY_NOT_READY 코드로 안내를 보이고 원본 보기를 권한다. */
public class MaskedCopyNotReadyException extends RuntimeException {

    public static final String CODE = "MASKED_COPY_NOT_READY";

    public MaskedCopyNotReadyException() {
        super("마스킹 사본이 아직 없습니다.");
    }
}
