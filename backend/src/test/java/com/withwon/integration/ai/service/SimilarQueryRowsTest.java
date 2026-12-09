package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.timeline.TimelineEventRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 비슷한 사례 후보가 여러 사건을 한 번에 읽는 결과 행(태깅 외 수법, 요약)의 고르기 규칙
class SimilarQueryRowsTest {

    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final AiAnalysisVersionRepository analyses = mock(AiAnalysisVersionRepository.class);
    private final AnalysisQueryService queries = new AnalysisQueryService(jobs, analyses, mock(TimelineEventRepository.class),
            mock(AiEvidenceRepository.class), mock(com.withwon.domain.incident.IncidentTransactionRepository.class),
            mock(com.withwon.domain.bank.BankSecurityEventRepository.class));

    private static AiJob job(long id, long incidentId, JobType type, boolean done) {
        AiJob job = new AiJob(incidentId, type, "fp", "key-" + id, "{}", "hash");
        ReflectionTestUtils.setField(job, "id", id);
        if (done) {
            job.complete(MaskingStatus.DONE, null, null, LocalDateTime.of(2026, 12, 8, 10, 0));
        }
        return job;
    }

    private static AiAnalysisVersion row(long id, long jobId, long incidentId, String reviewStatus) {
        AiAnalysisVersion row = mock(AiAnalysisVersion.class);
        when(row.getId()).thenReturn(id);
        when(row.getAiJobId()).thenReturn(jobId);
        when(row.getIncidentId()).thenReturn(incidentId);
        when(row.getReviewStatus()).thenReturn(reviewStatus);
        return row;
    }

    @Test
    void 수법_결과는_사건마다_성공한_가장_최근_작업의_행이다() {
        when(jobs.findAllByIncidentIdInAndJobTypeIn(anyCollection(), any())).thenReturn(List.of(
                job(1, 10, JobType.FRAUD_TYPE, true), job(5, 10, JobType.FRAUD_TYPE, true), job(7, 10, JobType.FRAUD_TYPE, false),
                job(2, 20, JobType.FRAUD_TYPE, true)));
        List<AiAnalysisVersion> rows = List.of(row(100, 1, 10, "PENDING"), row(500, 5, 10, "PENDING"), row(200, 2, 20, "PENDING"));
        when(analyses.findAllByAiJobIdIn(anyCollection())).thenReturn(rows);

        Map<Long, AiAnalysisVersion> picked = queries.fraudTypeRows(List.of(10L, 20L, 30L));

        assertThat(picked.get(10L).getId()).isEqualTo(500);
        assertThat(picked.get(20L).getId()).isEqualTo(200);
        assertThat(picked).doesNotContainKey(30L);
    }

    @Test
    void 요약_결과는_사건마다_반영된_버전이고_없는_사건은_빠진다() {
        when(jobs.findAllByIncidentIdInAndJobTypeIn(anyCollection(), any())).thenReturn(List.of(
                job(1, 10, JobType.SUMMARY, true), job(5, 10, JobType.SUMMARY, true), job(2, 20, JobType.SUMMARY, false)));
        // 사건 10은 승인한 첫 요약(100)이 있어 더 나중의 대기 요약(500)이 아니라 100이 반영된 버전이다. 사건 20은 결과 행이 없다.
        List<AiAnalysisVersion> rows = List.of(row(100, 1, 10, AiAnalysisVersion.REVIEW_APPROVED),
                row(500, 5, 10, AiAnalysisVersion.REVIEW_PENDING));
        when(analyses.findAllByAiJobIdIn(anyCollection())).thenReturn(rows);

        Map<Long, AiAnalysisVersion> applied = queries.appliedSummaryRows(List.of(10L, 20L));

        assertThat(applied.get(10L).getId()).isEqualTo(100);
        assertThat(applied).doesNotContainKey(20L);
    }
}
