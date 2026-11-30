package com.withwon.domain.timeline;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TimelineEventRepository extends JpaRepository<TimelineEvent, Long> {

    /** 정렬 컬럼이 없어 id 순이 시각순이다. */
    List<TimelineEvent> findAllByAnalysisVersionIdOrderByIdAsc(Long analysisVersionId);
}
