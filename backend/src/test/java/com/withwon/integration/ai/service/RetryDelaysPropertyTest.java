package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;

// application.properties의 재시도 간격 문자열이 AiJobService가 받는 모양(List<Duration>)으로 읽히는지 본다.
@SpringBootTest(classes = RetryDelaysPropertyTest.Holder.class)
class RetryDelaysPropertyTest {

    @Configuration
    static class Holder {
        @Value("${withwon.ai.job-queue.retry-delays}")
        List<Duration> delays;
    }

    @Autowired
    private Holder holder;

    @Test
    void 재시도_간격이_2초_10초_30초로_읽힌다() {
        assertThat(holder.delays).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(10), Duration.ofSeconds(30));
    }
}
