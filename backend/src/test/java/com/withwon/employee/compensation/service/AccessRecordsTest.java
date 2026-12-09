package com.withwon.employee.compensation.service;

import static com.withwon.employee.compensation.service.CompJudgeService.AccessRecord.NONE;
import static com.withwon.employee.compensation.service.CompJudgeService.AccessRecord.REMOTE_OR_NEW_DEVICE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.withwon.domain.bank.BankSecurityEvent;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

// 보안 이벤트(bank_security_events)를 거래별 접속 기록으로 바꾸는 규칙
class AccessRecordsTest {

    static BankSecurityEvent event(Long transactionId, String type, String data) {
        BankSecurityEvent event = BeanUtils.instantiateClass(BankSecurityEvent.class);
        ReflectionTestUtils.setField(event, "transactionId", transactionId);
        ReflectionTestUtils.setField(event, "eventType", type);
        ReflectionTestUtils.setField(event, "eventData", data);
        return event;
    }

    static String data(boolean newDevice, boolean remoteApp) {
        return "{\"ip\":\"1.2.3.4\",\"deviceId\":\"D1\",\"newDevice\":" + newDevice + ",\"remoteApp\":" + remoteApp + "}";
    }

    @Test
    void 새_기기_행이_있으면_원격이나_새_기기다() {
        assertThat(AccessRecords.byTransaction(List.of(event(1L, "LOGIN", data(true, false)))))
                .containsEntry(1L, REMOTE_OR_NEW_DEVICE);
    }

    @Test
    void 원격_앱_행이_있으면_원격이나_새_기기다() {
        assertThat(AccessRecords.byTransaction(List.of(event(1L, "DEVICE", data(false, true)))))
                .containsEntry(1L, REMOTE_OR_NEW_DEVICE);
    }

    @Test
    void 행은_있는데_모두_아니면_없음이다() {
        assertThat(AccessRecords.byTransaction(List.of(event(1L, "LOGIN", data(false, false)))))
                .containsEntry(1L, NONE);
    }

    @Test
    void 한_거래에_원격_행이_하나라도_있으면_원격이나_새_기기다() {
        assertThat(AccessRecords.byTransaction(List.of(event(1L, "LOGIN", data(false, false)),
                event(1L, "DEVICE", data(false, true))))).containsEntry(1L, REMOTE_OR_NEW_DEVICE);
    }

    @Test
    void 접속_기록이_아닌_행과_거래를_모르는_행은_쓰지_않는다() {
        assertThat(AccessRecords.byTransaction(List.of(event(1L, "WARNING", data(true, true)),
                event(null, "LOGIN", data(true, true))))).isEmpty();
    }

    @Test
    void 깨진_JSON은_조용히_넘기지_않고_예외로_드러낸다() {
        assertThatThrownBy(() -> AccessRecords.byTransaction(List.of(event(1L, "LOGIN", "{깨짐"))))
                .isInstanceOf(RuntimeException.class);
    }
}
