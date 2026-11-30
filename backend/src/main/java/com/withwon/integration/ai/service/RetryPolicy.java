package com.withwon.integration.ai.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 작업 큐 재시도 횟수와 간격의 주인이다. 횟수는 간격 목록의 길이고, n번째 재시도는 앞 시도가 끝나고 delays[n-1]이 지난 뒤에 한다.
 */
record RetryPolicy(List<Duration> delays) {

    boolean canRetry(int retryCount) {
        return retryCount < delays.size();
    }

    /** 처음 시도(retryCount 0)는 바로 돌린다. */
    boolean due(int retryCount, LocalDateTime lastFinishedAt, LocalDateTime now) {
        return retryCount == 0 || !now.isBefore(lastFinishedAt.plus(delays.get(retryCount - 1)));
    }
}
