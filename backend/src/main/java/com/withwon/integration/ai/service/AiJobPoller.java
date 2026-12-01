package com.withwon.integration.ai.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI 분석 작업을 주기적으로 처리한다. withwon.ai.job-queue.enabled가 true일 때만 켠다(기본 꺼짐 이유는 application.properties).
 * 하는 일은 AiJobService.runOnce를 부르는 것뿐이다.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "withwon.ai.job-queue.enabled", havingValue = "true")
public class AiJobPoller {

    static final long POLL_DELAY_MS = 3_000;

    private final AiJobService service;

    public AiJobPoller(AiJobService service) {
        this.service = service;
    }

    /** 워커가 하나라 앱이 뜰 때 RUNNING으로 남은 작업은 모두 중단된 것이다. 다시 처리하도록 되돌린다. */
    @EventListener(ApplicationReadyEvent.class)
    void recover() {
        service.requeueRunning();
    }

    // 앞 처리가 끝난 뒤 3초를 기다린다(fixedDelay). 처리가 길어도 겹쳐 돌지 않는다.
    @Scheduled(fixedDelay = POLL_DELAY_MS)
    void poll() {
        service.runOnce();
    }
}
