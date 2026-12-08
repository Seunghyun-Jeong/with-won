package com.withwon.integration.ai.service;

import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.client.LlmRefusedException;
import com.withwon.integration.ai.client.TransientCallException;
import com.withwon.integration.ai.dto.LlmReply;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** 진짜 LLM 대신 정해 둔 응답을 차례로 반환하고 받은 텍스트와 스키마를 남긴다. 응답 자리의 값이 REFUSE면 거절하고, ERROR면 다시 해도 안 되는 호출 오류를,
 * TEMPORARY면 일시적 호출 오류(TransientCallException)를 던진다. LLM 작업 테스트가 같이 쓴다. */
final class FakeLlm implements LlmClient {

    static final String REFUSE = "REFUSE";
    static final String ERROR = "ERROR";
    static final String TEMPORARY = "TEMPORARY";
    private final Deque<String> answers;
    final List<String> inputs = new ArrayList<>();
    final List<String> schemas = new ArrayList<>();

    FakeLlm(String... answers) {
        this.answers = new ArrayDeque<>(List.of(answers));
    }

    @Override
    public String provider() {
        return "FAKE";
    }

    @Override
    public String model() {
        return "fake-1";
    }

    @Override
    public LlmReply complete(String system, String user, String jsonSchema) {
        inputs.add(user);
        schemas.add(jsonSchema);
        String answer = answers.removeFirst();
        if (answer.equals(REFUSE)) {
            throw new LlmRefusedException("cyber");
        }
        if (answer.equals(ERROR)) {
            throw new IllegalStateException("호출 오류");
        }
        if (answer.equals(TEMPORARY)) {
            throw new TransientCallException("시간 초과", null);
        }
        return new LlmReply(answer, model());
    }

    /** 응답의 근거 한 건(evidence 항목) JSON. */
    static String ev(long fragmentId, String quote) {
        return "{\"fragmentId\": " + fragmentId + ", \"quote\": \"" + quote + "\"}";
    }
}
