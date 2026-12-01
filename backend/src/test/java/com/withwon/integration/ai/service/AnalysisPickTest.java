package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.integration.ai.service.AnalysisQueryService.Pick;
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
    void 작업이_없으면_둘_다_null이다() {
        Pick pick = AnalysisQueryService.pick(List.of());

        assertThat(pick.latest()).isNull();
        assertThat(pick.done()).isNull();
    }

    @Test
    void 끝난_작업이_둘이면_id가_큰_쪽을_고른다() {
        Pick pick = AnalysisQueryService.pick(List.of(done(9, AT), done(4, AT)));

        assertThat(pick.latest().getId()).isEqualTo(9);
        assertThat(pick.done().getId()).isEqualTo(9);
    }

    @Test
    void 옛_작업이_더_늦게_끝나_버전_번호가_커도_id가_큰_쪽을_고른다() {
        // 4번이 일시적 실패로 대기하다 9번보다 늦게 끝나면 4번 결과의 version_no가 더 크다. 목록 순서와 끝난 시각은 보지 않는다.
        Pick pick = AnalysisQueryService.pick(List.of(done(4, AT.plusMinutes(5)), done(9, AT)));

        assertThat(pick.done().getId()).isEqualTo(9);
    }

    @Test
    void 최신_작업이_실패면_latest는_실패_작업이고_done은_앞의_성공_작업이다() {
        Pick pick = AnalysisQueryService.pick(List.of(done(4, AT), failed(9)));

        assertThat(pick.latest().getId()).isEqualTo(9);
        assertThat(pick.done().getId()).isEqualTo(4);
    }

    @Test
    void 최신_작업이_대기_중이어도_done은_앞의_성공_작업이다() {
        Pick pick = AnalysisQueryService.pick(List.of(queued(9), done(4, AT)));

        assertThat(pick.done().getId()).isEqualTo(4);
    }

    @Test
    void 성공한_적이_없으면_done은_null이다() {
        Pick pick = AnalysisQueryService.pick(List.of(failed(9)));

        assertThat(pick.latest().getId()).isEqualTo(9);
        assertThat(pick.done()).isNull();
    }
}
