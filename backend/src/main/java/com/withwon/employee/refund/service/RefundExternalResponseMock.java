package com.withwon.employee.refund.service;

import com.withwon.employee.result.service.ApplicationProgressService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 금감원·영업점 연동이 생기기 전까지 쓰는 프로토타입 응답기. 금감원 제출과 영업점 지급 통지 뒤 delay-seconds가 지나면
 * 각각 환급 결정 통지와 지급 완료 결과가 온 것으로 처리한다. 자율배상도 영업점 지급 통지 뒤 같은 시간이 지나면 지급 완료를 받는다.
 * 실제 연동이 붙으면 이 빈을 끄고 수신 API가 같은 전이를 부르면 된다.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "withwon.mock.refund-response.enabled", havingValue = "true")
public class RefundExternalResponseMock {

    private final RefundProgressService service;
    private final ApplicationProgressService compensation;
    private final long delaySeconds;

    public RefundExternalResponseMock(RefundProgressService service, ApplicationProgressService compensation,
            @Value("${withwon.mock.refund-response.delay-seconds:5}") long delaySeconds) {
        this.service = service;
        this.compensation = compensation;
        this.delaySeconds = delaySeconds;
    }

    // 1초마다 확인하므로 실제 응답은 delay-seconds 뒤 최대 1초 안에 온다. 앞 처리가 끝난 뒤 기다리므로(fixedDelay) 겹쳐 돌지 않는다.
    @Scheduled(fixedDelay = 1_000)
    void poll() {
        service.advanceDue(delaySeconds);
        compensation.receiveDuePayouts(delaySeconds);
    }
}
