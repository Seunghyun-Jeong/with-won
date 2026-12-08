package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AnalysisStatusTest {

    private static AiJob job(long id, JobType type, JobStatus status) {
        AiJob job = new AiJob(1L, type, "fp", "key-" + id, "{}", "hash");
        ReflectionTestUtils.setField(job, "id", id);
        ReflectionTestUtils.setField(job, "status", status);
        return job;
    }

    private static List<AiJob> allDone() {
        return List.of(job(1, JobType.TIMELINE, JobStatus.DONE), job(2, JobType.SUMMARY, JobStatus.DONE),
                job(3, JobType.DOC_CHECK, JobStatus.DONE), job(4, JobType.TAGGING, JobStatus.DONE), job(5, JobType.FRAUD_TYPE, JobStatus.DONE));
    }

    @Test
    void 작업이_하나도_없으면_대기다() {
        assertThat(AnalysisQueryService.analysisStatus(List.of())).isEqualTo(AnalysisStatus.PENDING);
    }

    @Test
    void 분석_종류가_모두_끝나면_완료다() {
        assertThat(AnalysisQueryService.analysisStatus(allDone())).isEqualTo(AnalysisStatus.DONE);
    }

    @Test
    void 일부_종류만_끝났으면_대기다() {
        List<AiJob> jobs = List.of(job(1, JobType.TIMELINE, JobStatus.DONE), job(2, JobType.SUMMARY, JobStatus.DONE));
        assertThat(AnalysisQueryService.analysisStatus(jobs)).isEqualTo(AnalysisStatus.PENDING);
    }

    @Test
    void 하나라도_실행_중이면_실행_중이다() {
        List<AiJob> jobs = List.of(job(1, JobType.TIMELINE, JobStatus.DONE), job(2, JobType.SUMMARY, JobStatus.RUNNING));
        assertThat(AnalysisQueryService.analysisStatus(jobs)).isEqualTo(AnalysisStatus.RUNNING);
    }

    @Test
    void 실패와_실행_중이_같이_있으면_실패다() {
        List<AiJob> jobs = List.of(job(1, JobType.TIMELINE, JobStatus.FAILED), job(2, JobType.SUMMARY, JobStatus.RUNNING));
        assertThat(AnalysisQueryService.analysisStatus(jobs)).isEqualTo(AnalysisStatus.FAILED);
    }

    @Test
    void 재시도로_대기가_된_작업이_있으면_대기다() {
        List<AiJob> jobs = List.of(job(1, JobType.TIMELINE, JobStatus.DONE), job(2, JobType.SUMMARY, JobStatus.DONE),
                job(3, JobType.DOC_CHECK, JobStatus.DONE), job(4, JobType.TAGGING, JobStatus.QUEUED));
        assertThat(AnalysisQueryService.analysisStatus(jobs)).isEqualTo(AnalysisStatus.PENDING);
    }

    @Test
    void 같은_종류의_옛_작업이_실패여도_최신이_완료면_완료다() {
        List<AiJob> jobs = new java.util.ArrayList<>(allDone());
        jobs.add(job(0, JobType.TIMELINE, JobStatus.FAILED));
        assertThat(AnalysisQueryService.analysisStatus(jobs)).isEqualTo(AnalysisStatus.DONE);
    }
}
