package com.withwon.customer.evidence.controller;

/** 서류 내용 확인을 받을 수 없는 상태(409). code로 화면이 원인을 가린다: EVIDENCE_VERSION_STALE(다시 조회), CONFIRMATION_NOT_ALLOWED(막힌 서류, 동의 없음), PRECHECK_RETRY_NOT_ALLOWED(점검 재시도를 할 수 없는 서류). */
public class UploadConfirmationConflictException extends RuntimeException {

    public static final String STALE_VERSION = "EVIDENCE_VERSION_STALE";
    public static final String NOT_ALLOWED = "CONFIRMATION_NOT_ALLOWED";
    public static final String RETRY_NOT_ALLOWED = "PRECHECK_RETRY_NOT_ALLOWED";

    private final String code;

    public UploadConfirmationConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
