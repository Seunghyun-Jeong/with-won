package com.withwon.integration.ai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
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
@ConditionalOnExpression("${withwon.ai.job-queue.enabled:false} or ${withwon.ai.customer-precheck.enabled:false}")
public class AiJobPoller {

    static final long POLL_DELAY_MS = 3_000;

    private final AiJobService service;
    private final boolean fullQueueEnabled;

    public AiJobPoller(AiJobService service, @Value("${withwon.ai.job-queue.enabled:false}") boolean fullQueueEnabled) {
        this.service = service;
        this.fullQueueEnabled = fullQueueEnabled;
    }

    /** 워커가 하나라 앱이 뜰 때 RUNNING으로 남은 작업은 모두 중단된 것이다. 다시 처리하도록 되돌린다. */
    @EventListener(ApplicationReadyEvent.class)
    void recover() {
        if (fullQueueEnabled) service.requeueRunning();
        else service.recoverCustomerPrechecks();
    }

    // 앞 처리가 끝난 뒤 3초를 기다린다(fixedDelay). 처리가 길어도 겹쳐 돌지 않는다.
    @Scheduled(fixedDelay = POLL_DELAY_MS)
    void poll() {
        if (fullQueueEnabled) service.runOnce();
        else service.runCustomerPrechecks();
    }
}
