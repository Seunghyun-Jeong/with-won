package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

// 같은 자료를 다시 분석하지 않게 하는 fingerprint와 멱등성 키
class JobKeysTest {

    @Test
    void READ_멱등성_키는_서류_버전_번호이고_fingerprint는_파일_해시가_정한다() {
        assertThat(JobKeys.readKey(7)).isEqualTo("READ:7");
        assertThat(JobKeys.readFingerprint("a".repeat(64))).isEqualTo(JobKeys.readFingerprint("a".repeat(64)))
                .isNotEqualTo(JobKeys.readFingerprint("b".repeat(64))).hasSize(64);
    }

    @Test
    void 타임라인_fingerprint는_서류_순서와_상관없다() {
        Map<Long, String> forward = new LinkedHashMap<>();
        forward.put(1L, "aa");
        forward.put(2L, "bb");
        Map<Long, String> backward = new LinkedHashMap<>();
        backward.put(2L, "bb");
        backward.put(1L, "aa");

        assertThat(JobKeys.timelineFingerprint("timeline-v3", forward))
                .isEqualTo(JobKeys.timelineFingerprint("timeline-v3", backward));
    }

    @Test
    void 타임라인_fingerprint는_프롬프트_버전이나_파일이_바뀌면_달라진다() {
        Map<Long, String> files = Map.of(1L, "aa");

        String base = JobKeys.timelineFingerprint("timeline-v3", files);

        assertThat(JobKeys.timelineFingerprint("timeline-v4", files)).isNotEqualTo(base);
        assertThat(JobKeys.timelineFingerprint("timeline-v3", Map.of(1L, "ab"))).isNotEqualTo(base);
        assertThat(JobKeys.timelineFingerprint("timeline-v3", Map.of(1L, "aa", 2L, "bb"))).isNotEqualTo(base);
    }

    @Test
    void TIMELINE_멱등성_키는_100자_안이다() {
        String key = JobKeys.timelineKey(Long.MAX_VALUE, JobKeys.timelineFingerprint("timeline-v3", Map.of(1L, "aa")));

        assertThat(key).startsWith("TIMELINE:" + Long.MAX_VALUE + ":").hasSizeLessThanOrEqualTo(100);
    }
}
