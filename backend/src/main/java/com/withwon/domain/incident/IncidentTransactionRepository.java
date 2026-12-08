package com.withwon.domain.incident;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface IncidentTransactionRepository extends JpaRepository<IncidentTransaction, Long> {

    List<IncidentTransaction> findAllByIncident_IdOrderByIdAsc(Long incidentId);

    List<IncidentTransaction> findAllByIncident_IdAndTransaction_IdIn(Long incidentId, Collection<Long> transactionIds);

    List<IncidentTransaction> findAllByIncident_IdAndReviewStatusOrderByIdAsc(Long incidentId, String reviewStatus);

    boolean existsByReservedTransactionIdInAndIncident_IdNot(Collection<Long> transactionIds, Long incidentId);
}
