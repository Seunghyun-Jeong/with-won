package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.job;
import static com.withwon.employee.review.service.ReviewTestFixtures.version;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.employee.review.controller.AiChangePayload;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.dto.IncidentAnalysis.Change;
import com.withwon.integration.ai.service.AnalysisQueryService.Reflection;
import com.withwon.integration.ai.service.AnalysisQueryService.ResultVersion;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AiChangeReviewServiceTest {

    private static final long INCIDENT = 1L;

    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final AiChangeReviewService service = new AiChangeReviewService(queries);
    private final AiAnalysisVersion applied = version(1, 10, "APPROVED");
    private final AiAnalysisVersion pending = version(2, 20, "PENDING");

    @BeforeEach
    void reflection() {
        when(queries.resultVersion(INCIDENT, 2)).thenReturn(new ResultVersion(pending, JobType.TIMELINE));
        when(queries.resultVersion(INCIDENT, 1)).thenReturn(new ResultVersion(applied, JobType.TIMELINE));
        when(queries.reflection(INCIDENT, JobType.TIMELINE))
                .thenReturn(new Reflection(applied, List.of(new Change(pending, job(20, JobType.TIMELINE), 1L))));
    }

    @Test
    void 승인하면_승인_상태와_결정자_시각_결정_내용이_저장된다() {
        ReviewResult result = service.review(7, INCIDENT, "APPROVE", new AiChangePayload(2L), "근거를 확인함");

        assertThat(result).isEqualTo(new ReviewResult("2", "APPROVED"));
        assertThat(pending.getReviewStatus()).isEqualTo("APPROVED");
        assertThat(pending.getReviewedBy()).isEqualTo(7L);
        assertThat(pending.getReviewedAt()).isNotNull();
        assertThat(pending.getReviewData()).contains("\"decision\":\"APPROVE\"").contains("\"reason\":\"근거를 확인함\"")
                .contains("\"beforeAnalysisVersionId\":1");
    }

    @Test
    void 무시하면_무시_상태가_되고_반영된_버전은_그대로다() {
        ReviewResult result = service.review(7, INCIDENT, "DISMISS", new AiChangePayload(2L), null);

        assertThat(result).isEqualTo(new ReviewResult("2", "DISMISSED"));
        assertThat(pending.getReviewStatus()).isEqualTo("DISMISSED");
        assertThat(applied.getReviewStatus()).isEqualTo("APPROVED");
        assertThat(pending.getReviewData()).contains("\"decision\":\"DISMISS\"");
    }

    @Test
    void 대기_목록에_없는_버전은_409다() {
        assertThatThrownBy(() -> service.review(7, INCIDENT, "APPROVE", new AiChangePayload(1L), null))
                .isInstanceOf(ReviewStateConflictException.class);
        assertThat(applied.getReviewData()).isNull();
    }

    @Test
    void 다른_사건의_버전이나_변경안_종류가_아닌_버전은_404다() {
        when(queries.resultVersion(INCIDENT, 99)).thenThrow(new AnalysisVersionNotFoundException(99));

        assertThatThrownBy(() -> service.review(7, INCIDENT, "APPROVE", new AiChangePayload(99L), null))
                .isInstanceOf(AnalysisVersionNotFoundException.class);
    }

    @Test
    void 허용되지_않은_action은_400이다() {
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new AiChangePayload(2L), null))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThat(pending.getReviewStatus()).isEqualTo("PENDING");
    }
}
