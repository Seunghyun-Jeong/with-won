package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.JobType;
import java.util.List;
import org.junit.jupiter.api.Test;

// 이미 분석한 사건에 새 분석 종류를 채울 때 어떤 종류를 만들지(DB 없이). 큐에 넣는 쪽은 PastCaseSeederAiDbTest가 본다.
class AnalysisJobBackfillTest {

    @Test
    void 분석_네_종류가_있고_사건_분류가_없으면_사건_분류만_만든다() {
        assertThat(AiJobService.missingAnalysisTypes(List.of(JobType.TIMELINE, JobType.SUMMARY, JobType.DOC_CHECK, JobType.TAGGING)))
                .containsExactly(JobType.FRAUD_TYPE);
    }

    @Test
    void 작업이_하나도_없으면_모든_분석_종류를_만들고_다_있으면_만들지_않는다() {
        assertThat(AiJobService.missingAnalysisTypes(List.of())).containsExactlyElementsOf(JobType.ANALYSIS_TYPES);
        assertThat(AiJobService.missingAnalysisTypes(JobType.ANALYSIS_TYPES)).isEmpty();
    }

    @Test
    void 분석이_아닌_종류는_세지_않고_같은_종류가_여럿이어도_있는_것으로_본다() {
        assertThat(AiJobService.missingAnalysisTypes(List.of(JobType.READ, JobType.TIMELINE, JobType.TIMELINE)))
                .containsExactly(JobType.SUMMARY, JobType.DOC_CHECK, JobType.TAGGING, JobType.FRAUD_TYPE);
    }
}
