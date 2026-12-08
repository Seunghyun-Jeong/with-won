package com.withwon.domain.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AiAnalysisVersionRepository extends JpaRepository<AiAnalysisVersion, Long> {

    /** 사건의 가장 큰 버전 번호. 아직 없으면 0 */
    @Query("select coalesce(max(a.versionNo), 0) from AiAnalysisVersion a where a.incidentId = :incidentId")
    int maxVersionNo(@Param("incidentId") Long incidentId);

    List<AiAnalysisVersion> findAllByAiJobIdIn(Collection<Long> aiJobIds);

    Optional<AiAnalysisVersion> findTopByIncidentIdOrderByVersionNoDesc(Long incidentId);
}
