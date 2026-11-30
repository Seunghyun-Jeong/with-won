package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetryPolicyTest {

    private static final RetryPolicy POLICY =
            new RetryPolicy(List.of(Duration.ofSeconds(2), Duration.ofSeconds(10), Duration.ofSeconds(30)));
    private static final LocalDateTime FINISHED = LocalDateTime.of(2026, 11, 30, 12, 0, 0);

    @Test
    void 간격_목록_길이만큼만_다시_시도한다() {
        assertThat(POLICY.canRetry(0)).isTrue();
        assertThat(POLICY.canRetry(2)).isTrue();
        assertThat(POLICY.canRetry(3)).isFalse();
    }

    @Test
    void 처음_시도는_바로_돌린다() {
        assertThat(POLICY.due(0, null, FINISHED)).isTrue();
    }

    @Test
    void 첫_재시도는_2초_뒤에_돌린다() {
        assertThat(POLICY.due(1, FINISHED, FINISHED.plusSeconds(1))).isFalse();
        assertThat(POLICY.due(1, FINISHED, FINISHED.plusSeconds(2))).isTrue();
    }

    @Test
    void 세_번째_재시도는_30초_뒤에_돌린다() {
        assertThat(POLICY.due(3, FINISHED, FINISHED.plusSeconds(29))).isFalse();
        assertThat(POLICY.due(3, FINISHED, FINISHED.plusSeconds(30))).isTrue();
    }
}
