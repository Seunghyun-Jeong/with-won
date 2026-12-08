package com.withwon.integration.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.messages.BetaMessage;
import com.withwon.integration.ai.dto.LlmReply;
import org.junit.jupiter.api.Test;

// Claude 응답을 우리 응답으로 바꾸는 부분. 응답은 Messages API가 반환하는 JSON 구조 그대로 SDK로 읽는다(네트워크 없음).
class ClaudeLlmClientTest {

    private static BetaMessage message(String json) throws Exception {
        return ObjectMappers.jsonMapper().readValue(json, BetaMessage.class);
    }

    @Test
    void 텍스트_블록을_이어_붙이고_실제로_응답한_모델을_반환한다() throws Exception {
        BetaMessage m = message("""
                {"id": "msg_1", "type": "message", "role": "assistant", "model": "claude-sonnet-5",
                 "content": [{"type": "thinking", "thinking": "", "signature": "x"},
                             {"type": "text", "text": "{\\"events\\": "}, {"type": "text", "text": "[]}"}],
                 "stop_reason": "end_turn", "stop_sequence": null,
                 "usage": {"input_tokens": 10, "output_tokens": 5}}""");

        assertThat(ClaudeLlmClient.reply(m)).isEqualTo(new LlmReply("{\"events\": []}", "claude-sonnet-5"));
    }

    @Test
    void 거절이면_거절_분류를_담아_알린다() throws Exception {
        BetaMessage m = message("""
                {"id": "msg_2", "type": "message", "role": "assistant", "model": "claude-sonnet-5-5",
                 "content": [], "stop_reason": "refusal", "stop_sequence": null,
                 "stop_details": {"type": "refusal", "category": "cyber", "explanation": null},
                 "usage": {"input_tokens": 10, "output_tokens": 0}}""");

        assertThatThrownBy(() -> ClaudeLlmClient.reply(m)).isInstanceOf(LlmRefusedException.class)
                .hasMessage("cyber");
    }

    @Test
    void 호출_한도_초과는_일시적_실패로_바꾼다() {
        RuntimeException e = RateLimitException.builder().headers(Headers.builder().build())
                .body(JsonValue.from("rate")).build();

        assertThat(ClaudeLlmClient.translate(e)).isInstanceOf(TransientCallException.class).hasCause(e);
    }

    @Test
    void 서버_오류는_일시적_실패로_바꾼다() {
        RuntimeException e = InternalServerException.builder().statusCode(529).headers(Headers.builder().build())
                .body(JsonValue.from("overloaded")).build();

        assertThat(ClaudeLlmClient.translate(e)).isInstanceOf(TransientCallException.class).hasCause(e);
    }

    @Test
    void 연결_실패와_재시도_가능_오류는_일시적_실패로_바꾼다() {
        assertThat(ClaudeLlmClient.translate(new AnthropicIoException("연결 실패"))).isInstanceOf(TransientCallException.class);
        assertThat(ClaudeLlmClient.translate(new AnthropicRetryableException("재시도")))
                .isInstanceOf(TransientCallException.class);
    }

    @Test
    void 키_오류나_잘못된_요청은_다시_해도_같으므로_그대로_던진다() {
        RuntimeException unauthorized = UnauthorizedException.builder().headers(Headers.builder().build())
                .body(JsonValue.from("key")).build();
        RuntimeException badRequest = BadRequestException.builder().headers(Headers.builder().build())
                .body(JsonValue.from("bad")).build();

        assertThat(ClaudeLlmClient.translate(unauthorized)).isSameAs(unauthorized);
        assertThat(ClaudeLlmClient.translate(badRequest)).isSameAs(badRequest);
    }
}
