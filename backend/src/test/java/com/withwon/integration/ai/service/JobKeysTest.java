package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.JobType;
import com.withwon.global.util.Hashes;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import java.util.List;
import org.junit.jupiter.api.Test;

// 같은 자료를 다시 분석하지 않게 하는 fingerprint와 멱등성 키
class JobKeysTest {

    @Test
    void READ_멱등성_키는_서류_버전_번호이고_fingerprint는_파일_해시가_정한다() {
        assertThat(JobKeys.readKey(7)).isEqualTo("READ:7");
        assertThat(JobKeys.readFingerprint("a".repeat(64))).isEqualTo(JobKeys.readFingerprint("a".repeat(64)))
                .isNotEqualTo(JobKeys.readFingerprint("b".repeat(64))).hasSize(64);
    }

    private static String fingerprint(JobType type, String inputVersion, String model, List<String> documentKeys) {
        return JobKeys.analysisFingerprint(type, inputVersion, model, "order-v1", documentKeys);
    }

    @Test
    void 분석_fingerprint는_프롬프트_버전_모델_서류_목록이_바뀌면_달라진다() {
        List<String> docs = List.of("ID_CARD:aa");

        String base = fingerprint(JobType.TIMELINE, "timeline-v3", "m1", docs);

        assertThat(fingerprint(JobType.TIMELINE, "timeline-v4", "m1", docs)).isNotEqualTo(base);
        assertThat(fingerprint(JobType.TIMELINE, "timeline-v3", "m2", docs)).isNotEqualTo(base);
        assertThat(JobKeys.analysisFingerprint(JobType.TIMELINE, "timeline-v3", "m1", "order-v2", docs)).isNotEqualTo(base);
        assertThat(fingerprint(JobType.TIMELINE, "timeline-v3", "m1", List.of("ID_CARD:ab"))).isNotEqualTo(base);
        assertThat(fingerprint(JobType.TIMELINE, "timeline-v3", "m1", List.of("PHOTO:aa"))).isNotEqualTo(base);
        assertThat(fingerprint(JobType.TIMELINE, "timeline-v3", "m1", List.of("ID_CARD:aa", "PHOTO:bb"))).isNotEqualTo(base);
    }

    @Test
    void 분석_fingerprint는_받은_서류_순서를_그대로_쓴다() {
        assertThat(fingerprint(JobType.TIMELINE, "v", "m", List.of("ID_CARD:aa", "PHOTO:bb")))
                .isNotEqualTo(fingerprint(JobType.TIMELINE, "v", "m", List.of("PHOTO:bb", "ID_CARD:aa")));
    }

    @Test
    void 분석_fingerprint_공식() {
        assertThat(fingerprint(JobType.TIMELINE, "timeline-v3", "m1", List.of("ID_CARD:aa", "PHOTO:bb")))
                .isEqualTo(Hashes.sha256("TIMELINE\ntimeline-v3\nm1\norder-v1\nID_CARD:aa\nPHOTO:bb"));
    }

    @Test
    void 같은_입력이라도_종류가_다르면_fingerprint가_다르다() {
        assertThat(JobType.ANALYSIS_TYPES.stream().map(t -> fingerprint(t, "v1", "m", List.of("ID_CARD:aa"))).distinct()).hasSize(JobType.ANALYSIS_TYPES.size());
    }

    @Test
    void 분석_작업_멱등성_키는_모두_100자_안이다() {
        for (JobType type : JobType.ANALYSIS_TYPES) {
            String key = JobKeys.analysisKey(type, Long.MAX_VALUE, fingerprint(type, "v", "m", List.of("ID_CARD:aa")));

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

    private static SimilarInputs similar(long currentTag, long topCase, long topDecision, String... currentItems) {
        return new SimilarInputs(new SimilarInput(1, currentTag, 11, 12L, null, null), List.of(currentItems), List.of(
                new SimilarInput(topCase, 21, 22, null, topDecision, 80), new SimilarInput(3, 31, 32, 34L, 33L, 70),
                new SimilarInput(4, 41, 42, null, 43L, 60)));
    }

    @Test
    void 고르기_request_key는_입력이_같으면_같고_후보나_결과_버전이_바뀌면_달라진다() {
        String base = JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23));

        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23))).isEqualTo(base).hasSize(64);
        assertThat(JobKeys.similarFingerprint("similar-v1", "m1", similar(10, 2, 23))).isNotEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m2", similar(10, 2, 23))).isNotEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(11, 2, 23))).isNotEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 5, 23))).isNotEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 24))).isNotEqualTo(base);
    }

    @Test
    void 현재_사건의_판정_코드가_바뀌면_키가_바뀐다() {
        String base = JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23, "FT_NO_LOCK"));

        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23, "FT_NO_LOCK"))).isEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23, "FT_NO_LOCK", "EX_CARD"))).isNotEqualTo(base);
        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23))).isNotEqualTo(base);
    }

    @Test
    void 수법_결과_버전이_바뀌거나_생기면_키가_바뀐다() {
        SimilarInputs a = similar(10, 2, 23);
        SimilarInputs noFraud = new SimilarInputs(new SimilarInput(1, 10, 11, null, null, null), a.currentItemCodes(), a.candidates());

        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", noFraud))
                .isNotEqualTo(JobKeys.similarFingerprint("similar-v2", "m1", a));
    }

    @Test
    void 고르기_후보의_순서가_바뀌면_사례_번호가_달라져_키도_달라진다() {
        SimilarInputs a = similar(10, 2, 23);
        SimilarInputs swapped = new SimilarInputs(a.current(), a.currentItemCodes(),
                List.of(a.candidates().get(1), a.candidates().get(0), a.candidates().get(2)));

        assertThat(JobKeys.similarFingerprint("similar-v2", "m1", swapped))
                .isNotEqualTo(JobKeys.similarFingerprint("similar-v2", "m1", a));
    }

    @Test
    void 고르기_request_key는_100자_안이고_분석_작업_키와_겹치지_않는다() {
        String key = JobKeys.analysisKey(JobType.SIMILAR, Long.MAX_VALUE, JobKeys.similarFingerprint("similar-v2", "m1", similar(10, 2, 23)));

        assertThat(key).startsWith("SIMILAR:").hasSizeLessThanOrEqualTo(100);
    }
}
