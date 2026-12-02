package com.withwon.integration.ai.client;

import com.withwon.integration.ai.dto.LlmReply;

/**
 * 외부 LLM 한 번 호출하기. Claude, GPT, 내부 LLM을 이 뒤에서 바꿔 끼운다.
 * 받는 텍스트는 이미 마스킹된 텍스트여야 한다(MaskService.maskForLlm). 이 인터페이스는 마스킹하지 않는다.
 */
public interface LlmClient {

    /** ai_call_log.provider. Claude, GPT 등 */
    String provider();

    /** 호출하는 모델. 분석 작업의 request_key에 들어가 모델이나 LLM 구현을 바꾸면 저장한 결과를 다시 쓰지 않는다. */
    String model();

    /**
     * system은 시스템 프롬프트, user는 마스킹된 근거 텍스트, jsonSchema는 응답 JSON의 구조(JSON Schema 텍스트).
     * 구조를 API가 강제할 수 있는 LLM은 강제하고, 못 하는 LLM은 프롬프트로만 쓴다. 어느 쪽이든 작업 서비스가 재검사한다.
     * 안전 분류기가 거절하면 LlmRefusedException을 던진다.
     */
    LlmReply complete(String system, String user, String jsonSchema);
}
