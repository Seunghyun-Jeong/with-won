package com.withwon.domain.supplement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface SupplementRequestRepository extends JpaRepository<SupplementRequest, Long> {

    List<SupplementRequest> findAllByIncident_IdOrderByCreatedAtDesc(Long incidentId);

    java.util.Optional<SupplementRequest> findByIdAndIncident_IdAndIncident_Customer_Id(
            Long id, Long incidentId, Long customerId);

    java.util.Optional<SupplementRequest> findByIdAndIncident_Customer_Id(
            Long id, Long customerId);

    java.util.Optional<SupplementRequest> findByRequestKey(String requestKey);

    // EMP-02 deadline 표시용: 아직 고객 응답이 없는 보완요청 중 가장 이른 기한.
    @Query("""
            SELECT MIN(sr.dueAt) FROM SupplementRequest sr
            WHERE sr.incident.id = :incidentId
              AND sr.dueAt IS NOT NULL
              AND NOT EXISTS (
                  SELECT 1 FROM SupplementResponse resp WHERE resp.supplementRequest = sr
              )
            """)
    LocalDateTime findEarliestPendingDueAt(@Param("incidentId") Long incidentId);
}
