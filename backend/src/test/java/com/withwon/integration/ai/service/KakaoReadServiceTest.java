package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.TestFiles.kimWoori;
import static com.withwon.integration.ai.TestFiles.kimWooriAnswer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.withwon.integration.ai.dto.ChatMessage;
import com.withwon.integration.ai.dto.EvidenceFragment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class KakaoReadServiceTest {

    private final KakaoReadService service = new KakaoReadService();

    private List<ChatMessage> read(String text) {
        return service.read(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 헤더와_날짜_구분선은_fragment가_안_되고_메시지는_자기_줄의_시각을_갖는다() {
        List<ChatMessage> messages = read("""
                김민준 님과 카카오톡 대화
                저장한 날짜 : 2026년 11월 19일 오전 10:02

                2026년 11월 18일 오후 1:53
                2026년 11월 18일 오후 1:53, 김민준 : 첫째
                2026년 11월 19일 수요일
                2026년 11월 19일 오전 12:05, 김우리 : 둘째
                2026년 11월 19일 오후 12:30, 김우리 : 셋째
                """);

        assertThat(messages).extracting(ChatMessage::sentAt).containsExactly(
                LocalDateTime.of(2026, 11, 18, 13, 53),
                LocalDateTime.of(2026, 11, 19, 0, 5),
                LocalDateTime.of(2026, 11, 19, 12, 30));
        assertThat(messages.get(0).text()).isEqualTo("2026년 11월 18일 오후 1:53, 김민준 : 첫째");
    }

    @Test
    void 여러_줄_메시지가_한_fragment로_묶인다() {
        List<ChatMessage> messages = read("""
                김민준 님과 카카오톡 대화
                저장한 날짜 : 2026년 11월 19일 오전 10:02

                2026년 11월 18일 오후 1:53, 김민준 : 첫 줄
                둘째 줄

                셋째 줄
                2026년 11월 18일 오후 1:54, 김우리 : 다음 메시지
                """);

        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).text()).endsWith("첫 줄\n둘째 줄\n셋째 줄");
        assertThat(messages.get(1).text()).endsWith("다음 메시지");
    }

    @Test
    void 제목_이름이_발신자인_메시지는_OTHER_다른_사람은_SELF() {
        List<ChatMessage> messages = read("""
                김민준 수사관 님과 카카오톡 대화
                2026년 11월 18일 오후 1:53, 김민준 수사관 : 안녕하세요
                2026년 11월 18일 오후 1:54, 김우리 : 네
                """);

        assertThat(messages).extracting(ChatMessage::speaker).containsExactly("OTHER", "SELF");
    }

    @Test
    void 김우리_카톡_파일에서_ground_truth의_계좌와_예금주를_찾는다() throws IOException {
        List<ChatMessage> messages = service.read(kimWoori("07_카톡대화.txt"));
        JsonNode first = kimWooriAnswer().get("사기거래").get(0);

        assertThat(messages).hasSize(11);
        ChatMessage account = messages.stream().filter(m -> m.text().contains(first.get("acct").asString()))
                .findFirst().orElseThrow();
        assertThat(account.text()).contains(first.get("holder").asString());
        assertThat(account.speaker()).isEqualTo("OTHER");
        assertThat(account.sentAt()).isEqualTo(LocalDateTime.of(2026, 11, 18, 14, 27));
        ChatMessage amount = messages.stream().filter(m -> m.text().contains("300만원")).findFirst().orElseThrow();
        assertThat(amount.speaker()).isEqualTo("SELF");
        assertThat(amount.sentAt()).isEqualTo(LocalDateTime.of(2026, 11, 18, 14, 33));
    }

    @Test
    void 김우리_카톡_마스킹은_계좌와_이름을_바꾸고_날짜와_시각은_남긴다() throws IOException {
        List<EvidenceFragment> fragments = new KimWooriCase().addKakao().fragments;
        JsonNode first = kimWooriAnswer().get("사기거래").get(0);

        assertThat(fragments).hasSize(11).allMatch(f -> f.maskedText() != null);
        String account = fragments.stream().filter(f -> f.maskedText().contains("[받은계좌"))
                .findFirst().orElseThrow().maskedText();
        assertThat(account).doesNotContain(first.get("acct").asString()).contains("오후 2:27", "2026년 11월 18일");
        assertThat(fragments).noneMatch(f -> f.maskedText().contains("김민준") || f.maskedText().contains("김우리"));
    }

    @Test
    void 메시지_줄이_없으면_IllegalArgumentException() {
        assertThatThrownBy(() -> read("김민준 님과 카카오톡 대화\n[김민준] [오후 1:53] 안녕\n"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
