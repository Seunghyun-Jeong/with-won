package com.withwon.domain.review;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApplicationReviewRepository extends JpaRepository<ApplicationReview, Long> {

    List<ApplicationReview> findAllByIncidentIdAndReviewTypeOrderByIdAsc(Long incidentId, String reviewType);
}
