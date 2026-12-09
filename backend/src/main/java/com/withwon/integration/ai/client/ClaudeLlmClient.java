package com.withwon.integration.ai.client;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.withwon.integration.ai.dto.LlmReply;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claude Messages API(공식 Java SDK)로 LLM을 호출한다.
 *
 * <p>모델은 Claude Sonnet 5.5다(11-26 선택, 100만 토큰당 입력 $2, 출력 $10. Opus 5.5의 절반).
 * 12-09에 Opus 5.5(effort 기본값 medium)로 바꿨다가 같은 날 되돌렸다. effort는 보내지 않아 이 모델의 기본값 high를 쓴다.
 * temperature는 보내지 않는다. 이 모델은 기본값이 아닌 temperature, top_p, top_k를 400으로 거절하고, API 버전 2026-10-21부터는 모든 모델에서 보내기만 해도 400이다.
 * 결과의 일관성은 같은 입력이면 저장한 결과를 다시 쓰는 것(request_key에 모델 포함)과 입력 순서를 고정하는 것(AiJobService.select)으로 얻는다.
 * 응답 구조는 structured outputs(output_config.format)로 API가 강제한다. 작업 서비스의 형식 검사는 강제가 없는 다른 LLM을 위한 안전망이다.
 * 안전 분류기가 거절하면 서버가 거절 분류에 맞는 다른 모델로 넘겨 응답하게 한다(fallbacks default, 베타).
 * 보이스피싱 대화라 사기 수법 텍스트가 거절에 걸릴 수 있어서다. 그래서 응답한 모델을 LlmReply에 따로 담는다.
 * 시간 초과, 429, 5xx는 SDK가 2번 재시도하고, 그 뒤에도 실패하면 TransientCallException으로 바꿔 작업 큐(직원-4, 직원-8)에 넘긴다.
 * SDK 재시도는 같은 HTTP 요청을 몇 초 안에 다시 보내는 층이다. 없애면 타임라인 중간 호출 하나가 잠깐 막혀도 작업 전체를 다시 돌아
 * 앞 호출의 토큰을 또 쓴다. 대신 최악에는 HTTP 요청이 3 x (큐 재시도 횟수 + 1)번 나간다.
 */
@Component
public class ClaudeLlmClient implements LlmClient {

    static final String MODEL = "claude-sonnet-5-5";
    private static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    // 타임라인 응답은 수천 토큰으로 본다. 모자라면 잘린 JSON이 형식 오류로 잡힌다.
    private static final long MAX_TOKENS = 16_000L;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Logger log = LoggerFactory.getLogger(ClaudeLlmClient.class);

    private final AnthropicClient client;

    public ClaudeLlmClient(@Value("${anthropic.api.key:}") String apiKey) {
        this.client = AnthropicOkHttpClient.builder().apiKey(apiKey).build();
    }

    @Override
    public String provider() {
        return "Claude";
    }

    @Override
    public String model() {
        return MODEL;
    }

    @Override
    public LlmReply complete(String system, String user, String jsonSchema) {
        BetaJsonOutputFormat.Schema.Builder schema = BetaJsonOutputFormat.Schema.builder();
        JSON.readValue(jsonSchema, new TypeReference<Map<String, Object>>() {})
                .forEach((key, value) -> schema.putAdditionalProperty(key, JsonValue.from(value)));
        MessageCreateParams params = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(MAX_TOKENS)
                .system(system)
                .addUserMessage(user)
                .outputConfig(BetaOutputConfig.builder()
                        .format(BetaJsonOutputFormat.builder().schema(schema.build()).build()).build())
                .addBeta(FALLBACK_BETA)
                .fallbacksDefault()
                .build();
        BetaMessage message;
        try {
            message = client.beta().messages().create(params);
        } catch (RuntimeException e) {
            throw translate(e);
        }
        log.info("Claude {} 입력 {} 출력 {} 토큰, 끝 {}", message.model().asString(), message.usage().inputTokens(),
                message.usage().outputTokens(), message.stopReason().map(Object::toString).orElse("?"));
        return reply(message);
    }

    /** SDK가 스스로 재시도하는 기준(408, 409, 429, 5xx)과 같은 실패만 일시적으로 본다. 키 오류, 잘못된 요청은 다시 해도 같다. */
    static RuntimeException translate(RuntimeException e) {
        boolean transientFailure = e instanceof AnthropicIoException || e instanceof AnthropicRetryableException
                || e instanceof AnthropicServiceException service && isRetryableStatus(service.statusCode());
        return transientFailure ? new TransientCallException(e.getMessage(), e) : e;
    }

    private static boolean isRetryableStatus(int status) {
        return status == 408 || status == 409 || status == 429 || status >= 500;
    }

    static LlmReply reply(BetaMessage message) {
        if (message.stopReason().filter(BetaStopReason.REFUSAL::equals).isPresent()) {
            throw new LlmRefusedException(message.stopDetails().flatMap(d -> d.category())
                    .map(c -> c.asString()).orElse("unknown"));
        }
        String text = message.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text())
                .collect(Collectors.joining());
        return new LlmReply(text, message.model().asString());
    }
}
