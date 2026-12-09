package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// 서류 사본과 직원 응답의 AI 글이 같은 규칙을 쓴다. 규칙 자체는 DocumentMaskerTest도 함께 본다.
class PersonalInfoMaskTest {

    @Test
    void 계좌번호는_끝_4자리만_남긴다() {
        assertThat(PersonalInfoMask.mask("1002-123-456789")).isEqualTo("****-***-**6789");
        assertThat(PersonalInfoMask.mask("계좌 100212345678 로 송금")).isEqualTo("계좌 ********5678 로 송금");
    }

    @Test
    void 주민번호는_뒤_6자리를_가린다() {
        assertThat(PersonalInfoMask.mask("900512-2123456")).isEqualTo("900512-2******");
    }

    @Test
    void 휴대전화는_가운데를_가린다() {
        assertThat(PersonalInfoMask.mask("010-1234-5678")).isEqualTo("010-****-5678");
    }

    @Test
    void 금액_날짜_시각_일반전화_가명_라벨은_그대로_둔다() {
        String text = "3,000,000원 9500000원 2026-12-05 2026.12.05 14:30 02-123-4567 031-123-4567 [받은계좌1]";
        assertThat(PersonalInfoMask.mask(text)).isEqualTo(text);
    }

    @Test
    void null은_null이다() {
        assertThat(PersonalInfoMask.mask(null)).isNull();
        assertThat(PersonalInfoMask.maskJson(null)).isNull();
    }

    @Test
    void JSON은_중첩_객체와_배열의_문자열_값만_가린다() {
        String json = "{\"status\":\"VERIFIED\",\"version\":\"timeline-v4\",\"count\":1002123456789,\"rate\":1234.50,\"ok\":true,"
                + "\"evidence\":[{\"seq\":3,\"quote\":\"계좌 1002-123-456789\"}],\"text\":\"010-1234-5678\"}";

        assertThat(PersonalInfoMask.maskJson(json)).isEqualTo("{\"status\":\"VERIFIED\",\"version\":\"timeline-v4\","
                + "\"count\":1002123456789,\"rate\":1234.50,\"ok\":true,\"evidence\":[{\"seq\":3,\"quote\":\"계좌 ****-***-**6789\"}],"
                + "\"text\":\"010-****-5678\"}");
    }
}
