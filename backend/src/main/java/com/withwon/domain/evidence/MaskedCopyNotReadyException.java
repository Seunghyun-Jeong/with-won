package com.withwon.domain.evidence;

/**
 * 개인정보를 가린 사본이 아직 없다(409). 원본으로 대신하지 않는다. 화면은 code로 사본 문제임을, reason으로 기다리면 되는지
 * 아닌지를 가린다.
 */
public class MaskedCopyNotReadyException extends RuntimeException {

    public static final String CODE = "MASKED_COPY_NOT_READY";

    /** READING: 읽기가 끝나기 전이라 곧 생길 수 있다. UNAVAILABLE: 사본을 만들지 못했거나 사본 기능 이전 서류라 기다려도 생기지 않는다. */
    public enum Reason {
        READING("개인정보를 가리는 중입니다."),
        UNAVAILABLE("개인정보를 가린 사본을 만들지 못했습니다.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    private final Reason reason;

    public MaskedCopyNotReadyException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
