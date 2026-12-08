package com.withwon.domain.decision;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    Optional<Decision> findByRequestKey(String requestKey);

    List<Decision> findAllByApplication_IdOrderByVersionNoDesc(Long applicationId);

    List<Decision> findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(Long incidentId);

    /** 비슷한 사례 비교 대상: 이 사건이 아닌 사건의 자율배상 신청마다 최신 결정(version_no가 가장 큰 것). 결정 값은 거르지 않고 그대로 준다. */
    @Query("""
            select d from Decision d
            join fetch d.application a
            join fetch a.incident
            left join fetch d.calculation
            where a.applicationType = 'COMPENSATION'
              and a.incident.id <> :incidentId
              and d.versionNo = (select max(d2.versionNo) from Decision d2 where d2.application = a)
            """)
    List<Decision> findLatestCompensationDecisionsExcluding(@Param("incidentId") Long incidentId);
}
