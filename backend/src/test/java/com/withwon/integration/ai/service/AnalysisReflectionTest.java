package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobType;
import com.withwon.integration.ai.dto.IncidentAnalysis.Change;
import com.withwon.integration.ai.service.AnalysisQueryService.Reflection;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 같은 사건, 같은 종류 결과에서 반영된 버전과 대기 변경안을 고르는 규칙(직원-23)
class AnalysisReflectionTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 30, 10, 0);

    private static AiJob job(long id, String requestData) {
        AiJob job = new AiJob(1L, JobType.TIMELINE, "fp", "key-" + id, requestData, "hash");
        ReflectionTestUtils.setField(job, "id", id);
        return job;
    }

    private static AiAnalysisVersion row(long id, long jobId, String reviewStatus) {
        AiAnalysisVersion row = new AiAnalysisVersion(1L, jobId, (int) id, 0L, "{}");
        ReflectionTestUtils.setField(row, "id", id);
        ReflectionTestUtils.setField(row, "reviewStatus", reviewStatus);
        return row;
    }

    @Test
    void 결과가_없으면_반영된_버전도_대기_변경안도_없다() {
        Reflection reflection = AnalysisQueryService.reflection(List.of(), List.of());

        assertThat(reflection.applied()).isNull();
        assertThat(reflection.pending()).isEmpty();
    }

    @Test
    void 승인한_버전이_없으면_작업_id가_가장_작은_첫_버전이_자동으로_반영되고_그_뒤는_대기다() {
        // 버전 번호와 목록 순서가 아니라 작업 id로 고른다.
        List<AiJob> jobs = List.of(job(30, "{}"), job(10, "{}"), job(20, "{}"));
        List<AiAnalysisVersion> rows = List.of(row(3, 30, "PENDING"), row(1, 10, "PENDING"), row(2, 20, "PENDING"));

        Reflection reflection = AnalysisQueryService.reflection(jobs, rows);

        assertThat(reflection.applied().getId()).isEqualTo(1);
        assertThat(reflection.pending()).extracting(c -> c.version().getId()).containsExactly(2L, 3L);
    }

    @Test
    void 승인한_버전_중_작업_id가_가장_큰_것이_반영되고_그보다_뒤의_대기만_변경안이다() {
        List<AiJob> jobs = List.of(job(10, "{}"), job(20, "{}"), job(30, "{}"), job(40, "{}"));
        List<AiAnalysisVersion> rows = List.of(row(1, 10, "APPROVED"), row(2, 20, "APPROVED"), row(3, 30, "DISMISSED"),
                row(4, 40, "PENDING"));

        Reflection reflection = AnalysisQueryService.reflection(jobs, rows);

        assertThat(reflection.applied().getId()).isEqualTo(2);
        assertThat(reflection.pending()).extracting(c -> c.version().getId()).containsExactly(4L);
    }

    @Test
    void 반영된_버전보다_앞선_대기_버전은_변경안이_아니다() {
        // 뒤 버전을 먼저 승인하면 앞에 남은 대기 버전은 더 이상 반영될 일이 없다.
        List<AiJob> jobs = List.of(job(10, "{}"), job(20, "{}"), job(30, "{}"));
        List<AiAnalysisVersion> rows = List.of(row(1, 10, "PENDING"), row(2, 20, "PENDING"), row(3, 30, "APPROVED"));

        Reflection reflection = AnalysisQueryService.reflection(jobs, rows);

        assertThat(reflection.applied().getId()).isEqualTo(3);
        assertThat(reflection.pending()).isEmpty();
    }

    @Test
    void 전_버전은_작업_요청의_baseAnalysisVersionId이고_없으면_반영된_버전이다() {
        List<AiJob> jobs = List.of(job(10, "{}"), job(20, "{}"), job(30, "{\"baseAnalysisVersionId\": 1}"),
                job(40, "{\"baseAnalysisVersionId\": null}"));
        List<AiAnalysisVersion> rows = List.of(row(1, 10, "PENDING"), row(2, 20, "APPROVED"), row(3, 30, "PENDING"),
                row(4, 40, "PENDING"));

        Reflection reflection = AnalysisQueryService.reflection(jobs, rows);

        assertThat(reflection.pending()).extracting(Change::beforeVersionId).containsExactly(1L, 2L);
        assertThat(reflection.pending().get(0).version().getId()).isEqualTo(3);
    }
}
