package com.withwon.employee.review.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.review.ReviewHistory;
import java.util.ArrayList;
import java.util.List;
import org.springframework.test.util.ReflectionTestUtils;

/** 리뷰 서비스 단위 테스트가 같이 쓰는 행 만들기와 인메모리 리포지토리 */
public final class ReviewTestFixtures {

    private ReviewTestFixtures() {
    }

    static <T> T withId(T row, long id) {
        ReflectionTestUtils.setField(row, "id", id);
        return row;
    }

    static AiJob job(long id, JobType type) {
        return withId(new AiJob(1L, type, "fp", "key-" + id, "{}", "hash"), id);
    }

    static AiAnalysisVersion version(long id, long jobId, String reviewStatus) {
        AiAnalysisVersion row = withId(new AiAnalysisVersion(1L, jobId, (int) id, 0L, "{}"), id);
        ReflectionTestUtils.setField(row, "reviewStatus", reviewStatus);
        return row;
    }

    /** application_reviews를 인메모리로 쌓는 ReviewHistory. 저장하면 id를 1부터 매긴다. */
    public static final class InMemoryReviews {
        public final List<ApplicationReview> rows = new ArrayList<>();
        public final ReviewHistory history;

        public InMemoryReviews() {
            ApplicationReviewRepository repository = mock(ApplicationReviewRepository.class);
            when(repository.save(any(ApplicationReview.class))).thenAnswer(call -> {
                ApplicationReview row = call.getArgument(0);
                withId(row, rows.size() + 1L);
                rows.add(row);
                return row;
            });
            when(repository.findAllByIncidentIdAndReviewTypeOrderByIdAsc(anyLong(), anyString()))
                    .thenAnswer(call -> rows.stream().filter(r -> r.getIncidentId().equals(call.getArgument(0))
                            && r.getReviewType().equals(call.getArgument(1))).toList());
            this.history = new ReviewHistory(repository);
        }
    }
}
