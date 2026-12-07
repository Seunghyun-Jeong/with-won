package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.version;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.review.controller.DiscrepancyPayload;
import com.withwon.employee.review.service.DiscrepancyReviewService.Discrepancy;
import com.withwon.employee.review.service.ReviewTestFixtures.InMemoryReviews;
import com.withwon.integration.ai.dto.EvidenceReference;
import com.withwon.integration.ai.dto.EvidenceRef;
import com.withwon.integration.ai.dto.SummaryCheck;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Reflection;
import com.withwon.integration.ai.service.AnalysisQueryService.ResultVersion;
import com.withwon.integration.ai.service.EvidenceRefService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DiscrepancyReviewServiceTest {

    private static final long INCIDENT = 1L;

    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final EvidenceRefService evidenceRefs = mock(EvidenceRefService.class);
    private final InMemoryReviews reviews = new InMemoryReviews();
    private final DiscrepancyReviewService service = new DiscrepancyReviewService(queries, evidenceRefs, reviews.history);
    private final AiAnalysisVersion summary = version(3, 30, "APPROVED");
    private final List<EvidenceReference> refs = List.of(new EvidenceReference(11L, 2));

    @BeforeEach
    void summaryChecks() {
        when(queries.resultVersion(INCIDENT, 3)).thenReturn(new ResultVersion(summary, JobType.SUMMARY));
        when(queries.checks(summary)).thenReturn(List.of(new SummaryCheck("송금액 불일치", "VERIFIED", "[{\"seq\":1}]"),
                new SummaryCheck("송금 시각 불일치", "NEEDS_CHECK", "[]")));
        when(queries.reflection(INCIDENT, JobType.SUMMARY)).thenReturn(new Reflection(summary, List.of()));
        when(evidenceRefs.confirm(INCIDENT, refs)).thenReturn(List.of(new EvidenceRef(11L, 2, null, null, true)));
    }

    private ReviewResult resolve(String discrepancyId, String value, String reason) {
        return service.review(7, INCIDENT, "RESOLVE", new DiscrepancyPayload(discrepancyId, value, refs), reason);
    }

    @Test
    void 확정하면_확정값_AI값_근거_사유가_이력에_남는다() {
        ReviewResult result = resolve("3-0", "1,000,000원", "통장 사본으로 확인");

        assertThat(result).isEqualTo(new ReviewResult("3-0", "RESOLVED"));
        ApplicationReview row = reviews.rows.get(0);
        assertThat(row.getReviewType()).isEqualTo("DISCREPANCY");
        assertThat(row.getStatus()).isEqualTo("RESOLVED");
        assertThat(row.getNote()).isEqualTo("통장 사본으로 확인");
        assertThat(row.getEmployeeId()).isEqualTo(7L);
        assertThat(row.getReviewData()).contains("\"targetId\":\"3-0\"").contains("\"aiValue\":\"송금액 불일치\"")
                .contains("\"previousValue\":null").contains("\"confirmedValue\":\"1,000,000원\"")
                .contains("\"evidenceVersionId\":11").contains("\"seq\":2").contains("\"verified\":true");
    }

    @Test
    void 같은_불일치를_다시_확정하면_이전_값은_앞의_확정값이다() {
        resolve("3-0", "첫 값", "첫 사유");
        resolve("3-0", "둘째 값", "둘째 사유");
        resolve("3-1", "다른 불일치 값", "다른 사유");

        assertThat(reviews.rows.get(1).getReviewData()).contains("\"previousValue\":\"첫 값\"").contains("\"confirmedValue\":\"둘째 값\"");
        assertThat(reviews.rows.get(1).getPreviousReviewId()).isEqualTo(1L);
        assertThat(reviews.rows.get(1).getVersionNo()).isEqualTo(2);
        assertThat(reviews.rows.get(2).getReviewData()).contains("\"previousValue\":null");
        assertThat(reviews.rows.get(2).getPreviousReviewId()).isNull();
    }

    @Test
    void 조회는_확인_항목마다_AI_값과_가장_최근_확정을_준다() {
        resolve("3-0", "첫 값", "첫 사유");
        resolve("3-0", "둘째 값", "둘째 사유");

        List<Discrepancy> view = service.view(INCIDENT, summary);

        assertThat(view).hasSize(2);
        assertThat(view.get(0).discrepancyId()).isEqualTo("3-0");
        assertThat(view.get(0).aiValue()).isEqualTo("송금액 불일치");
        assertThat(view.get(0).aiStatus()).isEqualTo("VERIFIED");
        assertThat(view.get(0).aiEvidence()).isEqualTo("[{\"seq\":1}]");
        assertThat(view.get(0).reviewStatus()).isEqualTo("RESOLVED");
        assertThat(view.get(0).confirmedValue()).isEqualTo("둘째 값");
        assertThat(view.get(0).reason()).isEqualTo("둘째 사유");
        assertThat(view.get(0).resolvedBy()).isEqualTo(7L);
        assertThat(view.get(0).resolvedAt()).isNotNull();
        assertThat(view.get(1).reviewStatus()).isEqualTo("OPEN");
        assertThat(view.get(1).confirmedValue()).isNull();
    }

    @Test
    void 형식이_틀린_id는_400이다() {
        for (String id : List.of("abc", "3", "3-", "3-x", "-1-0")) {
            assertThatThrownBy(() -> resolve(id, "값", "사유")).isInstanceOf(ReviewRequestInvalidException.class);
        }
        assertThat(reviews.rows).isEmpty();
    }

    @Test
    void 이_사건의_요약_버전이_아니거나_인덱스가_범위_밖이면_404다() {
        when(queries.resultVersion(INCIDENT, 9)).thenThrow(new AnalysisVersionNotFoundException(9));
        when(queries.resultVersion(INCIDENT, 4)).thenReturn(new ResultVersion(version(4, 40, "PENDING"), JobType.TIMELINE));

        assertThatThrownBy(() -> resolve("9-0", "값", "사유")).isInstanceOf(AnalysisVersionNotFoundException.class);
        assertThatThrownBy(() -> resolve("4-0", "값", "사유")).isInstanceOf(AnalysisVersionNotFoundException.class);
        assertThatThrownBy(() -> resolve("3-2", "값", "사유")).isInstanceOf(ReviewTargetNotFoundException.class);
    }

    @Test
    void 반영된_요약_버전이_아니면_409다() {
        AiAnalysisVersion old = version(2, 20, "PENDING");
        when(queries.resultVersion(INCIDENT, 2)).thenReturn(new ResultVersion(old, JobType.SUMMARY));
        when(queries.checks(old)).thenReturn(List.of(new SummaryCheck("옛 항목", "VERIFIED", "[]")));

        assertThatThrownBy(() -> resolve("2-0", "값", "사유")).isInstanceOf(ReviewStateConflictException.class);
    }

    @Test
    void 사유가_없거나_action이_틀리면_400이다() {
        assertThatThrownBy(() -> resolve("3-0", "값", null)).isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new DiscrepancyPayload("3-0", "값", refs), "사유"))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThat(reviews.rows).isEmpty();
    }
}
