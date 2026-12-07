package com.withwon.domain.application;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    List<Application> findAllByIncident_IdOrderByIdAsc(Long incidentId);

    List<Application> findAllByIncident_IdInOrderByIdAsc(Collection<Long> incidentIds);
    List<Application> findAllByIncident_Customer_IdAndIncident_IdInOrderByIdAsc(Long customerId, List<Long> incidentIds);

    void deleteAllByIncident_Id(Long incidentId);

    List<Application> findAllBySubmitKey(String submitKey);

    Optional<Application> findByIdAndIncident_Id(Long id, Long incidentId);

    List<Application> findAllByIdInAndIncident_Id(List<Long> ids, Long incidentId);

    /**
     * 금감원 제출 뒤 seconds초가 지나 금감원 환급 결정(모의)을 받을 환급 신청. 제출 시각은 가장 최근 결정의 created_at이다
     * (결정을 정정하면 새 결정이 생겨 시계가 다시 돈다). created_at은 DB가 찍으므로 NOW()와 비교해야 앱 서버와 DB의
     * 시간대가 달라도 어긋나지 않는다.
     */
    @Query(value = """
            SELECT a.id FROM applications a
            WHERE a.application_type = 'REFUND'
              AND a.status = 'FSS_SUBMITTED'
              AND (SELECT MAX(d.created_at) FROM decisions d WHERE d.application_id = a.id)
                  <= NOW(6) - INTERVAL :seconds SECOND
            """, nativeQuery = true)
    List<Long> findRefundsDueForFssDecision(@Param("seconds") long seconds);

    /** 영업점 통지 뒤 seconds초가 지난 환급 신청. 통지는 상태 변경 없이 별도 이력으로 남긴다. */
    @Query(value = """
            SELECT a.id FROM applications a
            WHERE a.application_type = 'REFUND'
              AND a.status = 'REFUND_CONFIRMED'
              AND (SELECT MAX(h.created_at) FROM status_history h
                   WHERE h.application_id = a.id AND h.event_type = 'REFUND_BRANCH_NOTICE')
                  <= NOW(6) - INTERVAL :seconds SECOND
            """, nativeQuery = true)
    List<Long> findRefundsDueForBranchPayment(@Param("seconds") long seconds);
}
