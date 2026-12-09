package com.withwon.domain.incident;

import com.withwon.domain.application.Application;
import com.withwon.domain.employee.Employee;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    List<Incident> findAllByCustomer_IdOrderByCreatedAtDescIdDesc(Long customerId);

    Page<Incident> findAllByCustomer_IdOrderByCreatedAtDescIdDesc(Long customerId, Pageable pageable);

    Page<Incident> findAllByCustomer_IdAndStatusOrderByCreatedAtDescIdDesc(
            Long customerId, String status, Pageable pageable);

    Optional<Incident> findByIdAndCustomer_Id(Long id, Long customerId);

    @Query(value = """
            SELECT i.* FROM customer_saved_drafts saved
            JOIN incidents i ON i.id = saved.incident_id AND i.customer_id = saved.customer_id
            WHERE saved.customer_id = :customerId AND i.status = 'DRAFT'
              AND (SELECT MAX(draft_form.id)
                   FROM applications draft_app
                   JOIN application_form_versions draft_form ON draft_form.application_id = draft_app.id
                   WHERE draft_app.incident_id = i.id
                     AND draft_app.status = 'DRAFT' AND draft_form.version_type = 'DRAFT')
                  > COALESCE((SELECT MAX(submitted_form.id)
                              FROM incidents submitted_incident
                              JOIN applications submitted_app ON submitted_app.incident_id = submitted_incident.id
                              JOIN application_form_versions submitted_form ON submitted_form.application_id = submitted_app.id
                              WHERE submitted_incident.customer_id = saved.customer_id
                                AND submitted_form.version_type IN ('SUBMITTED', 'CONFIRMED')
                                AND submitted_form.submitted_at = submitted_incident.submitted_at), 0)
            """, nativeQuery = true)
    Optional<Incident> findSavedCustomerDraft(@Param("customerId") Long customerId);

    @Modifying
    @Query(value = """
            INSERT INTO customer_saved_drafts (customer_id, incident_id) VALUES (:customerId, :incidentId)
            ON DUPLICATE KEY UPDATE incident_id = :incidentId
            """, nativeQuery = true)
    void replaceSavedCustomerDraft(@Param("customerId") Long customerId, @Param("incidentId") Long incidentId);

    @Modifying
    @Query(value = "DELETE FROM customer_saved_drafts WHERE customer_id = :customerId", nativeQuery = true)
    void clearSavedCustomerDraft(@Param("customerId") Long customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i where i.id = :incidentId and i.customer.id = :customerId")
    Optional<Incident> findCustomerIncidentForUpdate(@Param("incidentId") Long incidentId, @Param("customerId") Long customerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Incident i set i.version = i.version + 1 where i.id = :incidentId")
    void advanceCustomerVersion(@Param("incidentId") Long incidentId);

    // 다음 사건번호 순번용(nextIncidentNumber). 해당 사건번호가 하나도 없으면 null.
    @Query(value = "SELECT MAX(CAST(SUBSTRING(incident_number, CHAR_LENGTH('" + Incident.NUMBER_PREFIX + "') + 1) AS UNSIGNED)) "
            + "FROM incidents WHERE incident_number LIKE '" + Incident.NUMBER_PREFIX + "%'", nativeQuery = true)
    Long findMaxPcNumber();

    // 번호 매기기 전용 잠금 행(incident_number_lock)을 트랜잭션이 끝날 때까지 잡는다.
    // 서로 다른 사건이 동시에 제출하면 최댓값을 같이 읽어 같은 번호를 받기 때문에 한 줄씩 지나가게 한다.
    // 사건 행이 아닌 별도 행을 잠그므로 롤백되면 번호도 같이 되돌아가 빈 번호가 생기지 않고,
    // 아직 이 방식이 아닌 옛 코드(최댓값 + 1만 쓰는)와도 같은 UNIQUE 제약으로 맞물린다.
    @Query(value = "SELECT id FROM incident_number_lock WHERE id = 1 FOR UPDATE", nativeQuery = true)
    Long lockIncidentNumberSequence();

    // 제출 트랜잭션 안에서 불러야 한다. 잠금 -> 최댓값 읽기 순서를 한곳에 둔다.
    default String nextIncidentNumber() {
        lockIncidentNumberSequence();
        Long maxNumber = findMaxPcNumber();
        return Incident.numberOf((maxNumber == null ? 0 : maxNumber) + 1);
    }

    Optional<Incident> findByCustomer_IdAndSubmitKey(Long customerId, String submitKey);

    // EMP-02: 직원 사건 목록·검색. DRAFT는 직원에게 항상 비공개라 고정 필터로 건다(직원-12).
    // applicationType은 Incident -> Application이 단방향 연관관계라 EXISTS 서브쿼리로 확인한다.
    @Query("""
            SELECT i FROM Incident i
            JOIN i.customer c
            WHERE i.status <> 'DRAFT'
              AND (:status IS NULL OR i.status = :status)
              AND (:keyword IS NULL OR i.incidentNumber LIKE CONCAT('%', :keyword, '%')
                   OR c.name LIKE CONCAT('%', :keyword, '%'))
              AND (:fraudType IS NULL OR EXISTS (
                      SELECT 1 FROM AiAnalysisVersion a
                      WHERE a.incidentId = i.id
                        AND CAST(FUNCTION('json_unquote', FUNCTION('json_extract', a.analysisData, '$.fraudType')) AS String) = :fraudType
                        AND a.aiJobId = (
                            SELECT MAX(result.aiJobId) FROM AiAnalysisVersion result
                            JOIN AiJob job ON job.id = result.aiJobId
                            WHERE result.incidentId = i.id
                              AND job.jobType = com.withwon.domain.ai.JobType.FRAUD_TYPE)))
              AND (:applicationType IS NULL OR EXISTS (
                      SELECT 1 FROM Application a
                      WHERE a.incident = i AND a.applicationType = :applicationType))
              AND (:assigned IS NULL
                   OR (:assigned = TRUE AND i.assignedEmployee IS NOT NULL)
                   OR (:assigned = FALSE AND i.assignedEmployee IS NULL))
              AND (:startDate IS NULL OR i.submittedAt >= :startDate)
              AND (:endDate IS NULL OR i.submittedAt <= :endDate)
            """)
    Page<Incident> search(
            @Param("keyword") String keyword,
            @Param("fraudType") String fraudType,
            @Param("status") String status,
            @Param("applicationType") String applicationType,
            @Param("assigned") Boolean assigned,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable);

    // EMP-02 대시보드 통계: 상태별 건수. 전체 접수 사건 기준이라 검색 필터와 무관하게 집계한다.
    @Query("""
            SELECT i.status AS status, COUNT(i) AS count FROM Incident i
            WHERE i.status <> 'DRAFT'
            GROUP BY i.status
            """)
    List<StatusCount> countGroupedByStatus();

    // EMP-02 대시보드 통계: 미배정 건수.
    long countByStatusNotAndAssignedEmployeeIsNull(String excludedStatus);

    // EMP-02 대시보드 통계: 기한 임박 건수.
    // 접수 전 지급정지 기한(Application.initialDueAt/extendedDueAt)은 이미 제출된 사건에는
    // 의미가 없어서 쓰지 않는다 — 접수 후 실제로 마감까지 이어지는 기한은 보완요청(SupplementRequest)의
    // dueAt뿐이다. 아직 고객 응답(SupplementResponse)이 없는 보완요청만 "대기 중"으로 보고 센다.
    // "임박" 기준 = 24시간
    @Query("""
            SELECT COUNT(DISTINCT i) FROM Incident i
            WHERE i.status <> 'DRAFT'
              AND EXISTS (
                  SELECT 1 FROM SupplementRequest sr
                  WHERE sr.incident = i
                    AND sr.dueAt <= :deadlineThreshold
                    AND NOT EXISTS (
                        SELECT 1 FROM SupplementResponse resp
                        WHERE resp.supplementRequest = sr
                    )
              )
            """)
    long countUrgent(@Param("deadlineThreshold") LocalDateTime deadlineThreshold);

    // EMP-04: 미배정 사건 자기배정(직원-13). assigned_employee_id IS NULL 조건을 WHERE에 걸어서
    // UPDATE 자체를 원자적 선점으로 만든다 — 두 직원이 동시에 호출해도 DB가 한쪽만 영향 row 1을 주고
    // 나머지는 0을 받는다(엔티티를 읽어서 null 체크 후 저장하는 방식은 이 보장이 안 됨, race 생김).
    // JPQL UPDATE는 영속성 컨텍스트를 거치지 않아 @Version이 자동 증가하지 않으므로 직접 올린다.
    // status는 RECEIVED일 때만 배정 가능(직원-44 상태 머신: 접수 → 검토중은 배정으로만 전이).
    @Modifying
    @Query("""
            UPDATE Incident i
               SET i.assignedEmployee = :employee,
                   i.assignedAt = :assignedAt,
                   i.status = 'IN_REVIEW',
                   i.version = i.version + 1
             WHERE i.id = :incidentId
               AND i.status = 'RECEIVED'
               AND i.assignedEmployee IS NULL
            """)
    int assignIfUnassigned(
            @Param("incidentId") Long incidentId,
            @Param("employee") Employee employee,
            @Param("assignedAt") LocalDateTime assignedAt);

    // 진행 현황 실시간 신호용. 사건과 그 신청의 @Version은 어떤 수정이든 오르기만 하므로 합과 개수가 바뀌면 화면에 보일 값이 바뀐 것이다.
    @Query(value = """
            SELECT i.id AS incidentId, i.version AS incidentVersion,
                   COALESCE(SUM(a.version), 0) AS applicationVersionSum, COUNT(a.id) AS applicationCount
            FROM incidents i LEFT JOIN applications a ON a.incident_id = i.id
            WHERE i.id IN (:incidentIds)
            GROUP BY i.id, i.version
            """, nativeQuery = true)
    List<ProgressVersions> findProgressVersions(@Param("incidentIds") Collection<Long> incidentIds);

    interface ProgressVersions {
        Long getIncidentId();

        Long getIncidentVersion();

        Long getApplicationVersionSum();

        Long getApplicationCount();
    }

    // countGroupedByStatus() 결과용 projection.
    interface StatusCount {
        String getStatus();

        Long getCount();
    }
}
