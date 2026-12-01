package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.ChatMessage;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 카카오톡 대화 내보내기 파일(UTF-8) 하나를 메시지 목록으로 반환한다.
 * 안드로이드 내보내기 형식만 지원한다. PC와 iOS 형식("[이름] [오후 1:53] 본문" 등)은 지원하지 않고 메시지 줄이 없으면 오류로 낸다.
 * 발신자가 제목의 상대 이름과 같으면 OTHER, 아니면 SELF다. 단체방(상대가 여럿)은 다루지 않는다.
 */
@Service
public class KakaoReadService {

    private static final Pattern TITLE = Pattern.compile("^(.+) 님과 카카오톡 대화$");
    private static final Pattern MESSAGE = Pattern.compile(
            "^(\\d{4})년 (\\d{1,2})월 (\\d{1,2})일 (오전|오후) (\\d{1,2}):(\\d{2}), (.+?) : (.*)$");
    // 날짜가 바뀔 때 들어가는 날짜 구분선: "2026년 11월 18일 오후 1:53" 또는 "2026년 11월 18일 수요일"
    private static final Pattern DATE_LINE = Pattern.compile(
            "^\\d{4}년 \\d{1,2}월 \\d{1,2}일 ((오전|오후) \\d{1,2}:\\d{2}|\\S+요일)$");

    public List<ChatMessage> read(byte[] file) {
        List<String> lines = new String(file, StandardCharsets.UTF_8).lines().toList();
        Matcher title = TITLE.matcher(lines.isEmpty() ? "" : lines.get(0).strip());
        if (!title.matches()) {
            throw new IllegalArgumentException("카톡 대화 내보내기(안드로이드) 형식이 아님: 제목 줄이 \"X 님과 카카오톡 대화\"가 아니다");
        }
        String other = title.group(1);

        List<String> speakers = new ArrayList<>();
        List<LocalDateTime> sentAts = new ArrayList<>();
        List<StringBuilder> texts = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            Matcher m = MESSAGE.matcher(line);
            if (m.matches()) {
                int hour = TimeNormalizer.hour24(Integer.parseInt(m.group(5)), m.group(4).equals("오후"));
                sentAts.add(LocalDateTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)), hour, Integer.parseInt(m.group(6))));
                speakers.add(m.group(7).equals(other) ? "OTHER" : "SELF");
                texts.add(new StringBuilder(line));
            } else if (!line.isBlank() && !DATE_LINE.matcher(line).matches() && !texts.isEmpty()) {
                texts.get(texts.size() - 1).append('\n').append(line); // 여러 줄 메시지의 이어진 줄. 첫 메시지 전 헤더는 버린다
            }
        }
        if (texts.isEmpty()) {
            throw new IllegalArgumentException("카톡 메시지 줄이 하나도 없음(안드로이드 내보내기 형식만 지원)");
        }
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            messages.add(new ChatMessage(speakers.get(i), sentAts.get(i), texts.get(i).toString()));
        }
        return messages;
    }
}
