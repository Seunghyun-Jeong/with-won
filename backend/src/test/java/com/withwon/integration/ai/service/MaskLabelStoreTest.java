package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.MaskLabel.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaskLabelStoreTest {

    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final MaskLabelStore store = new MaskLabelStore(jobs);

    private static final MaskLabel VICTIM = new MaskLabel("[피해자]", Kind.PERSON, "한소윤");

    @Test
    void 동시에_돈_READ_작업이_같은_라벨을_각자_저장해도_하나로_읽는다() {
        readJobs(List.of(VICTIM), List.of(VICTIM, new MaskLabel("[인물1]", Kind.PERSON, "변상철")), List.of(VICTIM));

        List<MaskLabel> labels = store.labels(1L);

        assertThat(labels).containsExactly(VICTIM, new MaskLabel("[인물1]", Kind.PERSON, "변상철"));
        // 예전에는 여기서 Duplicate key로 LLM 작업이 실패했다
        assertThat(new LabelLinker(labels, List.of("[피해자]")).display("[피해자]")).isEqualTo("한소윤");
    }

    @Test
    void 같은_라벨에_값이_다르면_둘_다_남긴다() {
        MaskLabel other = new MaskLabel("[인물1]", Kind.PERSON, "주예린");
        readJobs(List.of(new MaskLabel("[인물1]", Kind.PERSON, "변상철")), List.of(other));

        assertThat(store.labels(1L)).hasSize(2).contains(other);
    }

    @SafeVarargs
    private void readJobs(List<MaskLabel>... newLabels) {
        List<AiJob> done = java.util.Arrays.stream(newLabels).map(labels -> {
            AiJob job = mock(AiJob.class);
            when(job.getResultData()).thenReturn(store.resultData(labels));
            return job;
        }).toList();
        when(jobs.findAllByIncidentIdAndJobTypeAndStatusOrderByIdAsc(1L, JobType.READ, JobStatus.DONE)).thenReturn(done);
    }
}
