package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.ai.AiAnalysisVersion;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AnalysisPickTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 30, 10, 0);

    private static AiJob queued(long id) {
        AiJob job = new AiJob(1L, JobType.TIMELINE, "fp", "key-" + id, "{}", "hash");
        ReflectionTestUtils.setField(job, "id", id);
        return job;
    }

    private static AiJob done(long id, LocalDateTime finishedAt) {
        AiJob job = queued(id);
        job.complete(MaskingStatus.DONE, null, null, finishedAt);
        return job;
    }

    private static AiJob failed(long id) {
        AiJob job = queued(id);
        job.fail(JobError.LLM_FORMAT, null, null, AT);
        return job;
    }

    @Test
    void 작업이_없으면_null이다() {
        assertThat(AnalysisQueryService.latest(List.of())).isNull();
    }

    @Test
    void 끝난_작업이_둘이면_id가_큰_쪽을_고른다() {
        assertThat(AnalysisQueryService.latest(List.of(done(9, AT), done(4, AT))).getId()).isEqualTo(9);
    }

    @Test
    void 옛_작업이_더_늦게_끝나_버전_번호가_커도_id가_큰_쪽을_고른다() {
        // 4번이 일시적 실패로 대기하다 9번보다 늦게 끝나면 4번 결과의 version_no가 더 크다. 목록 순서와 끝난 시각은 보지 않는다.
        assertThat(AnalysisQueryService.latest(List.of(done(4, AT.plusMinutes(5)), done(9, AT))).getId()).isEqualTo(9);
    }

    @Test
    void 실패한_작업이나_대기_중인_작업도_id가_크면_최신이다() {
        assertThat(AnalysisQueryService.latest(List.of(done(4, AT), failed(9))).getId()).isEqualTo(9);
        assertThat(AnalysisQueryService.latest(List.of(queued(9), done(4, AT))).getId()).isEqualTo(9);
    }

    private static AiJob docCheck(long id) {
        AiJob job = new AiJob(1L, JobType.DOC_CHECK, "fp", "key-" + id, "{}", "hash");
        ReflectionTestUtils.setField(job, "id", id);
        return job;
    }

    private static AiAnalysisVersion row(long id, long jobId) {
        AiAnalysisVersion row = new AiAnalysisVersion(1L, jobId, 1, 0L, "{\"documents\":[]}");
        ReflectionTestUtils.setField(row, "id", id);
        return row;
    }

    @Test
    void 서류_점검은_결과가_없으면_빈_값이다() {
        assertThat(AnalysisQueryService.pickDocChecks(List.of(docCheck(3)), List.of())).isEmpty();
        assertThat(AnalysisQueryService.pickDocChecks(List.of(), List.of())).isEmpty();
    }

    @Test
    void 서류_점검은_결과_행이_있는_작업_중_id가_큰_것을_고르고_승인_상태는_보지_않는다() {
        var picked = AnalysisQueryService.pickDocChecks(List.of(docCheck(3), docCheck(5)), List.of(row(30, 3), row(50, 5))).orElseThrow();

        assertThat(picked.version().getId()).isEqualTo(50);
        assertThat(picked.latestJob()).isTrue();
    }

    @Test
    void 서류_점검은_더_새_작업이_있으면_그_작업이_결과를_못_냈어도_이전_결과를_주되_최신이_아니라고_표시한다() {
        // 7번이 실패, 대기, 실행 중이거나 건너뛴 경우 모두 결과 행이 없다
        var picked = AnalysisQueryService.pickDocChecks(List.of(docCheck(3), docCheck(7)), List.of(row(30, 3))).orElseThrow();

        assertThat(picked.version().getId()).isEqualTo(30);
        assertThat(picked.latestJob()).isFalse();
    }
}
