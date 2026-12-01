package com.withwon.integration.ai.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

// CLOVA 호출 예외 중 다시 해 볼 만한 것만 TransientCallException으로 바꾸는지 본다(네트워크 없음).
class ClovaOcrClientTest {

    @Test
    void 시간_초과와_연결_실패는_일시적_실패로_바꾼다() {
        RuntimeException e = new ResourceAccessException("timeout", new IOException("Read timed out"));

        assertThat(ClovaOcrClient.translate(e)).isInstanceOf(TransientCallException.class).hasCause(e);
    }

    @Test
    void 서버_오류는_일시적_실패로_바꾼다() {
        RuntimeException e = HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류",
                new HttpHeaders(), new byte[0], null);

        assertThat(ClovaOcrClient.translate(e)).isInstanceOf(TransientCallException.class).hasCause(e);
    }

    @Test
    void 호출_한도_초과는_일시적_실패로_바꾼다() {
        RuntimeException e = HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "한도 초과",
                new HttpHeaders(), new byte[0], null);

        assertThat(ClovaOcrClient.translate(e)).isInstanceOf(TransientCallException.class).hasCause(e);
    }

    @Test
    void 키_오류_같은_4xx는_그대로_던진다() {
        RuntimeException e = HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "키 오류",
                new HttpHeaders(), new byte[0], null);

        assertThat(ClovaOcrClient.translate(e)).isSameAs(e);
    }
}
