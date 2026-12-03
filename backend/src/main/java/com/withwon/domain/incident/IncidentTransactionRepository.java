package com.withwon.domain.incident;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface IncidentTransactionRepository extends JpaRepository<IncidentTransaction, Long> {

    List<IncidentTransaction> findAllByIncident_IdOrderByIdAsc(Long incidentId);

    List<IncidentTransaction> findAllByIncident_IdAndTransaction_IdIn(Long incidentId, Collection<Long> transactionIds);

    // 고객이 거래를 고를 때, 다른 사건에서 이미 확정된 거래인지 본다(reserved_transaction_id는 확정된 행에만 채워진다).
    boolean existsByReservedTransactionIdInAndIncident_IdNot(Collection<Long> transactionIds, Long incidentId);

    List<IncidentTransaction> findAllByIncident_IdAndReviewStatusOrderByIdAsc(Long incidentId, String reviewStatus);
}
