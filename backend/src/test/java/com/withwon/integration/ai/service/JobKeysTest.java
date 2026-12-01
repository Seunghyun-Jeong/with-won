package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.JobType;
import com.withwon.global.util.Hashes;
import java.util.LinkedHashMap;
import java.util.List;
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

        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", forward))
                .isEqualTo(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", backward));
    }

    @Test
    void 타임라인_fingerprint는_프롬프트_버전이나_파일이_바뀌면_달라진다() {
        Map<Long, String> files = Map.of(1L, "aa");

        String base = JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", files);

        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v4", files)).isNotEqualTo(base);
        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", Map.of(1L, "ab"))).isNotEqualTo(base);
        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", Map.of(1L, "aa", 2L, "bb"))).isNotEqualTo(base);
    }

    @Test
    void TIMELINE_멱등성_키는_100자_안이다() {
        String key = JobKeys.analysisKey(JobType.TIMELINE, Long.MAX_VALUE, JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", Map.of(1L, "aa")));

        assertThat(key).startsWith("TIMELINE:" + Long.MAX_VALUE + ":").hasSizeLessThanOrEqualTo(100);
    }

    @Test
    void TIMELINE_fingerprint는_종류를_더하기_전_공식과_같다() {
        Map<Long, String> files = new LinkedHashMap<>();
        files.put(2L, "bb");
        files.put(1L, "aa");

        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", files))
                .isEqualTo(Hashes.sha256("TIMELINE\ntimeline-v3\n1:aa\n2:bb"));
    }

    @Test
    void 같은_자료와_버전이라도_종류가_다르면_fingerprint가_다르다() {
        Map<Long, String> files = Map.of(1L, "aa");

        assertThat(List.of(JobType.TIMELINE, JobType.SUMMARY, JobType.DOC_CHECK, JobType.TAGGING).stream()
                .map(t -> JobKeys.analysisFingerprint(t, "v1", files)).distinct()).hasSize(4);
    }

    @Test
    void 분석_작업_멱등성_키는_모두_100자_안이다() {
        for (JobType type : List.of(JobType.TIMELINE, JobType.SUMMARY, JobType.DOC_CHECK, JobType.TAGGING)) {
            String key = JobKeys.analysisKey(type, Long.MAX_VALUE, JobKeys.analysisFingerprint(type, "v", Map.of(1L, "aa")));

            assertThat(key).startsWith(type.name() + ":" + Long.MAX_VALUE + ":").hasSizeLessThanOrEqualTo(100);
        }
    }

    @Test
    void 담당자_요청_키는_100자_안이고_직원과_키마다_다르며_자동_작업_키와_앞부분이_다르다() {
        String key = JobKeys.manualKey(Long.MAX_VALUE, Long.MAX_VALUE, "k".repeat(500));

        assertThat(key).startsWith("MANUAL:" + Long.MAX_VALUE + ":").hasSizeLessThanOrEqualTo(100);
        assertThat(JobKeys.manualKey(1, 2, "a")).isEqualTo(JobKeys.manualKey(1, 2, "a"))
                .isNotEqualTo(JobKeys.manualKey(1, 3, "a")).isNotEqualTo(JobKeys.manualKey(1, 2, "b"))
                .isNotEqualTo(JobKeys.manualKey(2, 2, "a"));
        assertThat(List.of(JobType.values())).noneMatch(t -> key.startsWith(t.name() + ":"));
    }

    @Test
    void 분류_작업_키는_같은_서류_버전과_입력_버전이면_같고_입력_버전이나_파일_해시가_바뀌면_다르다() {
        String sha = "a".repeat(64);
        String fingerprint = JobKeys.classifyFingerprint("classify-v1\nOTHER", sha);

        assertThat(JobKeys.classifyKey(7, fingerprint)).isEqualTo(JobKeys.classifyKey(7, JobKeys.classifyFingerprint("classify-v1\nOTHER", sha)));
        assertThat(JobKeys.classifyKey(7, fingerprint)).startsWith("CLASSIFY:7:")
                .isNotEqualTo(JobKeys.classifyKey(8, fingerprint));
        assertThat(JobKeys.classifyFingerprint("classify-v2\nOTHER", sha)).isNotEqualTo(fingerprint);
        assertThat(JobKeys.classifyFingerprint("classify-v1\nOTHER", "b".repeat(64))).isNotEqualTo(fingerprint);
        assertThat(fingerprint).hasSize(64).isNotEqualTo(JobKeys.readFingerprint(sha));
    }

    @Test
    void 분류_작업_키는_100자_안이고_READ_키_앞부분과_겹치지_않는다() {
        String key = JobKeys.classifyKey(Long.MAX_VALUE, JobKeys.classifyFingerprint("v", "a".repeat(64)));

        assertThat(key).hasSizeLessThanOrEqualTo(100).doesNotStartWith(JobKeys.READ_KEY_PREFIX);
    }
}
