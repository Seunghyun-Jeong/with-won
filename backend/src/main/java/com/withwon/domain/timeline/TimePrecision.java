package com.withwon.domain.timeline;

/**
 * timeline_events.time_precision 값은 팀원과 정할 값이다.
 * 날짜와 시각을 알면 MINUTE, 날짜만 알면 DAY(그날 00:00), 날짜를 모르면 UNKNOWN(occurred_at이 null).
 */
public enum TimePrecision {
    MINUTE, DAY, UNKNOWN
}
