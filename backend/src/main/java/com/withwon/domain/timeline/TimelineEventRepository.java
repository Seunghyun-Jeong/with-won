package com.withwon.domain.timeline;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TimelineEventRepository extends JpaRepository<TimelineEvent, Long> {

    /**
     * 보여 줄 타임라인 결과 버전의 행(고쳐진 옛 행 포함)과 사건 단위로 담당자가 더한 행(analysis_version_id가 없음).
     * 지금 보이는 항목은 VisibleTimeline.of로 고른다. 보여 줄 결과 버전이 없으면 analysisVersionId는 null이다.
     */
    @Query("select e from TimelineEvent e where e.analysisVersionId = :analysisVersionId "
            + "or (e.incidentId = :incidentId and e.analysisVersionId is null) order by e.id")
    List<TimelineEvent> findShownRows(@Param("analysisVersionId") Long analysisVersionId, @Param("incidentId") Long incidentId);
}
