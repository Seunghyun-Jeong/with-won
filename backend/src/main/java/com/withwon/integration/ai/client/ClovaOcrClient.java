package com.withwon.integration.ai.client;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * CLOVA OCR General(V2)에 파일 하나를 보내고 응답 JSON을 그대로 반환한다. 파싱은 ClovaOcrParser가 한다.
 * 원본 사진은 인식 엔진(CLOVA)까지만 가고 LLM에는 가지 않는다(CLAUDE.md 규칙).
 *
 * <p>시간 초과, 연결 실패, 429, 5xx는 TransientCallException으로 바꿔 던져 작업 큐(직원-8)가 다시 시도하게 한다. 그 밖의 4xx는 그대로 던진다.
 */
@Component
public class ClovaOcrClient {

    // 측정값이 아니라 10쪽 PDF 한 번 호출을 기준으로 잡은 추정 제안값이다. 응답 제한이 없으면 하나뿐인 워커가 멈출 수 있다.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(120);

    private final RestClient http = RestClient.builder().requestFactory(requestFactory()).build();
    private final String url;
    private final String secret;

    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    public ClovaOcrClient(@Value("${ocr.api.url}") String url, @Value("${ocr.api.key}") String secret) {
        this.url = url;
        this.secret = secret;
    }

    /** format: pdf, png, jpg. PDF는 한 번에 10쪽까지라 ReadService가 나눠서 보낸다. */
    public String recognize(byte[] data, String format) {
        // 키가 없어도 앱은 떠야 하므로(OCR을 안 쓰는 기능, 팀원 PC) 부를 때 막는다.
        if (url.isBlank() || secret.isBlank()) {
            throw new IllegalStateException("backend/.env나 환경변수에 OCR_API_URL, OCR_API_KEY가 없어 OCR을 부를 수 없음");
        }
        Map<String, Object> body = Map.of(
                "version", "V2",
                "requestId", UUID.randomUUID().toString(),
                "timestamp", System.currentTimeMillis(),
                "lang", "ko",
                "images", List.of(Map.of(
                        "format", format,
                        "name", "document",
                        "data", Base64.getEncoder().encodeToString(data))));
        try {
            return http.post()
                    .uri(url)
                    .header("X-OCR-SECRET", secret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RuntimeException e) {
            throw translate(e);
        }
    }

    static RuntimeException translate(RuntimeException e) {
        boolean transientFailure = e instanceof ResourceAccessException || e instanceof HttpServerErrorException
                || e instanceof HttpClientErrorException.TooManyRequests;
        return transientFailure ? new TransientCallException(e.getMessage(), e) : e;
    }
}
