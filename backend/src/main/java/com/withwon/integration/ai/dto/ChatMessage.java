package com.withwon.integration.ai.dto;

import java.time.LocalDateTime;

/**
 * 카톡 대화에서 파싱한 메시지 하나. fragment 표의 kind=MESSAGE 한 행이 되고, seq는 KakaoReadService가 반환한 목록 순서(1부터)다.
 * speaker는 SELF(대화를 내보낸 사람 = 피해자 쪽) 또는 OTHER(대화 상대)다.
 * text는 내보낸 줄 그대로(날짜, 시각, 발신자 이름 포함)라 sent_at과 시각이 두 번 들어간다.
 * 타임라인은 LLM이 옮긴 날짜, 시각 표현이 근거 fragment의 마스킹된 텍스트에 있어야 살리므로(TimelineService.shownIn) 본문만 두면 카톡 항목의 시각이 버려진다.
 * 이름은 마스킹(Pseudonymizer)이 가명 라벨로 바꾼다.
 * LLM 입력용 EvidenceFragment를 만들 때는 speaker를 null로 둔다. 발신자가 텍스트 안에 있고, SELF와 OTHER를 찍으면 LlmTask의 READING_RULES와
 * 프롬프트 버전을 바꿔야 해서다. 마스킹(MaskInput)에는 SELF, OTHER를 넣는다.
 */
public record ChatMessage(String speaker, LocalDateTime sentAt, String text) {
}
