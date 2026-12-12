package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.service.CompensationCheckItemService;
import com.withwon.employee.compensation.service.CompensationCheckItemService.EffectiveJudgement;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 비슷한 사례 고르기 자동 생성에서 SQL 밖의 규칙(요청자 없음, 같은 입력이면 재사용, 한 사건 실패가 다른 사건을 막지 않음).
// 대상 사건을 고르는 조건은 AiJobRepository.findIncidentsReadyForSimilar의 쿼리라 DB가 있어야 돈다.
class SimilarJobAutoCreateTest {

    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final SimilarCaseFinder finder = mock(SimilarCaseFinder.class);
    private final CompensationCheckItemService checkItems = mock(CompensationCheckItemService.class);
    private AiJobService service;

    @BeforeEach
    void setUp() {
        var tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var llm = mock(LlmClient.class);
        when(llm.model()).thenReturn("model");
        service = new AiJobService(jobs, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, finder, checkItems, null, null, mock(TransactionRepository.class),
                new TransactionTemplate(tm), llm, List.of(Duration.ofSeconds(1)));
        when(jobs.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private void ready(long incidentId, String code) {
        var ranking = mock(SimilarCaseFinder.Ranking.class);
        when(checkItems.effective(incidentId)).thenReturn(new EffectiveJudgement(Set.of(code), false));
        when(finder.rank(incidentId, Set.of(code))).thenReturn(Optional.of(ranking));
        when(finder.inputs(ranking)).thenReturn(new SimilarInputs(new SimilarInput(incidentId, 1, 2, 3L, null, null),
                List.of(code), List.of()));
    }

    @Test
    void 대상_사건이_없으면_판정도_작업_생성도_하지_않는다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of());

        service.createSimilarJobsForReady();

        verify(checkItems, never()).effective(org.mockito.ArgumentMatchers.anyLong());
        verify(jobs, never()).save(any());
    }

    @Test
    void 조건을_채운_사건에는_요청자가_없는_SIMILAR_작업을_만든다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of(7L));
        ready(7L, "A1");

        service.createSimilarJobsForReady();

        var saved = ArgumentCaptor.forClass(AiJob.class);
        verify(jobs).save(saved.capture());
        assertThat(saved.getValue().getJobType()).isEqualTo(JobType.SIMILAR);
        assertThat(saved.getValue().getIncidentId()).isEqualTo(7L);
        assertThat(saved.getValue().getRequestedBy()).isNull();
    }

    @Test
    void 같은_입력의_작업이_이미_있으면_다시_만들지_않는다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of(7L));
        ready(7L, "A1");
        when(jobs.findByRequestKey(any())).thenReturn(Optional.of(mock(AiJob.class)));

        service.createSimilarJobsForReady();

        verify(jobs, never()).save(any());
    }

    @Test
    void 비교할_사례가_없는_사건은_건너뛰고_다음_사건을_계속한다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of(6L, 7L));
        when(checkItems.effective(6L)).thenReturn(new EffectiveJudgement(Set.of(), false));
        var ranking = mock(SimilarCaseFinder.Ranking.class);
        when(finder.rank(6L, Set.of())).thenReturn(Optional.of(ranking));
        when(finder.inputs(ranking)).thenThrow(new SimilarCaseUnavailableException("비교할 결정 사례가 없음"));
        ready(7L, "A1");

        service.createSimilarJobsForReady();

        var saved = ArgumentCaptor.forClass(AiJob.class);
        verify(jobs).save(saved.capture());
        assertThat(saved.getValue().getIncidentId()).isEqualTo(7L);
    }

    @Test
    void 한_사건의_판정이_예기치_않게_실패해도_다음_사건_작업은_만든다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of(6L, 7L));
        when(checkItems.effective(6L)).thenThrow(new IllegalStateException("데이터 이상"));
        ready(7L, "A1");

        service.createSimilarJobsForReady();

        var saved = ArgumentCaptor.forClass(AiJob.class);
        verify(jobs).save(saved.capture());
        assertThat(saved.getValue().getIncidentId()).isEqualTo(7L);
    }

    @Test
    void 자동_생성_대상_조회는_1분_간격으로만_한다() {
        when(jobs.findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of());
        var t0 = java.time.Instant.parse("2026-01-01T00:00:00Z");

        service.createSimilarJobsIfDue(t0);
        service.createSimilarJobsIfDue(t0.plusSeconds(30));
        verify(jobs, org.mockito.Mockito.times(1)).findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong());

        service.createSimilarJobsIfDue(t0.plusSeconds(60));
        verify(jobs, org.mockito.Mockito.times(2)).findIncidentsReadyForSimilar(any(), org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void 자동_생성은_요약_태깅_사건_분류가_성공한_뒤에만_한다() {
        assertThat(AiJobService.SIMILAR_PREREQUISITES)
                .containsExactlyInAnyOrder(JobType.SUMMARY, JobType.TAGGING, JobType.FRAUD_TYPE);
    }
}
