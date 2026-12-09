package com.withwon.domain.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface TransactionRepository extends JpaRepository<BankTransaction, Long> {

    // EMP-36: 모의 입금이 이미 된 결정은 역분개 정책이 정해지기 전까지 정정을 막는다.
    boolean existsByDecisionId(Long decisionId);

    // 환급 입금은 환급 신청 하나에 한 번만 한다.
    boolean existsByApplicationId(Long applicationId);

    // 다른 사건이 잡은 거래(selectable 조건)의 정의는 직원 확정 화면의 {@link #findReviewCandidates}와 같아 한쪽을 고치면 다른 쪽도 고쳐야 한다.
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.account_id AS accountId,
                   t.counterparty_bank AS counterpartyBank,
                   t.amount AS amount,
                   t.occurred_at AS transactedAt,
                   CASE WHEN t.counterparty_account IS NULL THEN NULL
                        ELSE CONCAT('****', RIGHT(t.counterparty_account, 4)) END AS maskedRecipient,
                   CASE WHEN NOT EXISTS (
                            SELECT 1 FROM incident_transactions selected
                            WHERE selected.incident_id <> :incidentId
                              AND selected.reserved_transaction_id = t.id
                        ) THEN 1 ELSE 0 END AS selectable
            FROM transactions t
            JOIN accounts a ON a.id = t.account_id
            WHERE a.customer_id = :customerId
              AND a.active = TRUE
              AND t.direction = 'OUT'
              AND (:accountId IS NULL OR a.id = :accountId)
              AND (:startDate IS NULL OR t.occurred_at >= :startDate)
              AND (:endDate IS NULL OR t.occurred_at < :endDate)
            ORDER BY t.occurred_at DESC, t.id DESC
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM transactions t
            JOIN accounts a ON a.id = t.account_id
            WHERE a.customer_id = :customerId
              AND a.active = TRUE
              AND t.direction = 'OUT'
              AND (:accountId IS NULL OR a.id = :accountId)
              AND (:startDate IS NULL OR t.occurred_at >= :startDate)
              AND (:endDate IS NULL OR t.occurred_at < :endDate)
            """,
            nativeQuery = true)
    Page<TransactionSearchProjection> searchCustomerTransactions(
            @Param("customerId") Long customerId,
            @Param("incidentId") Long incidentId,
            @Param("accountId") Long accountId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable);

    // 직원-27 대조와 직원이 고를 목록. 해지한 계좌의 지난 거래도 피해 거래일 수 있어 active로 거르지 않는다.
    // direction 값 'OUT'은 ERD ledger_tx.direction(OUT 출금 / IN 입금)을 따른다.
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount
            FROM transactions t
            JOIN accounts a ON a.id = t.account_id
            WHERE a.customer_id = :customerId
              AND t.direction = 'OUT'
              AND t.occurred_at >= :from
              AND t.occurred_at < :to
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<OutgoingTransactionProjection> findOutgoingByCustomer(
            @Param("customerId") Long customerId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /**
     * EMP-11 거래 구역: 직원이 확정할 후보. 사건 고객의 모든 출금 거래를 시각순으로 주고, 이 사건의 검토 상태(행이 없으면 null)와
     * 다른 사건이 잡았는지를 같이 준다. 해지한 계좌의 지난 거래도 피해 거래일 수 있어 {@link #findOutgoingByCustomer}처럼 active로 거르지 않는다.
     * 다른 사건이 잡은 거래의 정의는 {@link #searchCustomerTransactions}의 selectable 조건과 같아 한쪽을 고치면 다른 쪽도 고쳐야 한다.
     */
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount,
                   mine.review_status AS reviewStatus,
                   CASE WHEN EXISTS (
                            SELECT 1 FROM incident_transactions selected
                            WHERE selected.incident_id <> :incidentId
                              AND selected.reserved_transaction_id = t.id
                        ) THEN 1 ELSE 0 END AS reservedByOtherIncident
            FROM transactions t
            JOIN accounts a ON a.id = t.account_id
            LEFT JOIN incident_transactions mine
                   ON mine.transaction_id = t.id AND mine.incident_id = :incidentId
            WHERE a.customer_id = :customerId
              AND t.direction = 'OUT'
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<TransactionReviewProjection> findReviewCandidates(
            @Param("customerId") Long customerId, @Param("incidentId") Long incidentId);

    /**
     * 사건에 고른 출금 거래(incident_transactions)의 시각순 목록. 담당자가 거절한 거래(REJECTED)는 뺀다. 이 규칙이 "고른 거래"의 정의라
     * 보유 정보의 받은 계좌(CaseKnownReader)와 업로드 사전 점검이 같이 쓴다.
     * 사건별 합계({@link #sumSelectedOutgoingByIncident})도 같은 정의라 한쪽을 고치면 다른 쪽도 고쳐야 한다.
     */
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount,
                   a.account_number AS customerAccountNumber
            FROM incident_transactions it
            JOIN incidents i ON i.id = it.incident_id
            JOIN transactions t ON t.id = it.transaction_id
            LEFT JOIN accounts a ON a.id = t.account_id AND a.customer_id = i.customer_id
            WHERE it.incident_id = :incidentId
              AND it.review_status <> 'REJECTED'
              AND t.direction = 'OUT'
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<OutgoingTransactionProjection> findSelectedOutgoing(@Param("incidentId") Long incidentId);

    /**
     * 사건별 피해금액(고른 출금 거래 금액 합)과 거래 수. 고른 거래의 정의(REJECTED 제외, 출금만)는 {@link #findSelectedOutgoing}과 같다.
     * 한쪽을 고치면 다른 쪽도 고쳐야 한다. 고른 거래가 없는 사건은 행이 없다.
     */
    @Query(value = """
            SELECT it.incident_id AS incidentId,
                   SUM(t.amount) AS totalAmount,
                   COUNT(*) AS transactionCount
            FROM incident_transactions it
            JOIN transactions t ON t.id = it.transaction_id
            WHERE it.incident_id IN (:incidentIds)
              AND it.review_status <> 'REJECTED'
              AND t.direction = 'OUT'
            GROUP BY it.incident_id
            """, nativeQuery = true)
    List<IncidentDamageProjection> sumSelectedOutgoingByIncident(@Param("incidentIds") Collection<Long> incidentIds);

    // EMP-21: 확정하려는 거래가 그 사건 고객 소유의 출금 거래인지 검증하면서 금액도 같이 가져온다.
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount
            FROM transactions t
            JOIN accounts a ON a.id = t.account_id
            WHERE t.id IN (:transactionIds)
              AND a.customer_id = :customerId
              AND t.direction = 'OUT'
            """, nativeQuery = true)
    List<OutgoingTransactionProjection> findByIdsAndCustomer(
            @Param("transactionIds") Collection<Long> transactionIds, @Param("customerId") Long customerId);

    // EMP-21: 확정된 거래 목록과 금액. confirmedDamageAmount 합산에 쓴다.
    @Query(value = """
            SELECT t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount
            FROM incident_transactions it
            JOIN transactions t ON t.id = it.transaction_id
            WHERE it.incident_id = :incidentId
              AND it.review_status = 'CONFIRMED'
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<OutgoingTransactionProjection> findConfirmed(@Param("incidentId") Long incidentId);

    // EMP-28: 자율배상 판정(CompJudgeService.CaseTx)은 EX_FACE/EX_CARD/EX_EFIN을 거래 채널·상대 유형으로 가르기 때문에
    // 다른 조회에는 없는 channel, counterparty_type까지 가져온다. 화면이 EMP-29 저장 요청을 만들 수 있게 incident_transactions.id도 준다.
    // 거래 집합 조건(CONFIRMED, compensation_target)은 findConfirmedCompensationTargets와 같아 한쪽을 고치면 다른 쪽도 고쳐야 한다.
    @Query(value = """
            SELECT it.id AS incidentTransactionId,
                   t.id AS transactionId,
                   t.amount AS amount,
                   t.occurred_at AS occurredAt,
                   t.counterparty_account AS counterpartyAccount,
                   t.channel AS channel,
                   t.counterparty_type AS counterpartyType
            FROM incident_transactions it
            JOIN transactions t ON t.id = it.transaction_id
            WHERE it.incident_id = :incidentId
              AND it.review_status = 'CONFIRMED'
              AND it.compensation_target = TRUE
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<CompensationTransactionProjection> findConfirmedForCompensation(@Param("incidentId") Long incidentId);

    // EMP-29/31: 점검 결과·산정은 거래별 배상 대상 금액과(EMP-29) 계좌별 합산(EMP-31)이 둘 다 필요해 incident_transactions.id와
    // 받는 계좌를 같이 가져온다.
    @Query(value = """
            SELECT it.id AS incidentTransactionId,
                   t.id AS transactionId,
                   t.amount AS amount,
                   t.counterparty_bank AS counterpartyBank,
                   t.counterparty_account AS counterpartyAccount
            FROM incident_transactions it
            JOIN transactions t ON t.id = it.transaction_id
            WHERE it.incident_id = :incidentId
              AND it.review_status = 'CONFIRMED'
              AND it.compensation_target = TRUE
            ORDER BY t.occurred_at, t.id
            """, nativeQuery = true)
    List<CompensationTargetTransaction> findConfirmedCompensationTargets(@Param("incidentId") Long incidentId);
}
