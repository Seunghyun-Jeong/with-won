package com.withwon.domain.timeline;

/**
 * timeline_events.time_precision 값은 팀원과 정할 값이다.
 * 날짜와 시각을 알면 MINUTE, 날짜만 알면 DAY(그날 00:00), 날짜를 모르면 UNKNOWN(occurred_at이 null).
 * 날짜는 모르고 시각만 알면 TIME이다. occurred_at은 DATETIME이라 날짜 자리를 비울 수 없어 TIME_ONLY_DATE로 채우고,
 * 읽는 쪽은 TIME일 때 시각 부분만 쓴다(날짜는 의미 없음). 직원이 직접 입력하는 경우에만 생긴다.
 */
public enum TimePrecision {
    MINUTE, DAY, TIME, UNKNOWN;

    public static final java.time.LocalDate TIME_ONLY_DATE = java.time.LocalDate.of(1970, 1, 1);
}
