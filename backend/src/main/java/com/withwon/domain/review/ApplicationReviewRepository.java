package com.withwon.domain.review;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApplicationReviewRepository extends JpaRepository<ApplicationReview, Long> {

    List<ApplicationReview> findAllByIncidentIdAndReviewTypeOrderByIdAsc(Long incidentId, String reviewType);

    // EMP-34: 이 행을 고친 더 새 버전이 있으면(다른 행이 이 id를 previous_review_id로 가리킴) 지금 보이는 버전이 아니다.
    boolean existsByPreviousReviewId(Long previousReviewId);
}
