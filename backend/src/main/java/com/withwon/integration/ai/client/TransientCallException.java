package com.withwon.integration.ai.client;

/**
 * 다시 하면 될 수 있는 외부 호출 실패(시간 초과, 연결 실패, 호출 한도 초과, 서버 오류). 작업 큐는 이 예외만 보고 재시도한다.
 * 큐가 Anthropic SDK나 RestClient 예외를 직접 알면 LLM이나 OCR을 바꿔 끼울 때 큐도 고쳐야 해서, 클라이언트가 이 예외로 바꿔 던진다.
 */
public class TransientCallException extends RuntimeException {
    public TransientCallException(String message, Throwable cause) {
        super(message, cause);
    }
}
