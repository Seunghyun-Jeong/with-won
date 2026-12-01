package com.withwon.domain.incident;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidentTransactionRepository extends JpaRepository<IncidentTransaction, Long> {

    List<IncidentTransaction> findAllByIncident_IdOrderByIdAsc(Long incidentId);
}
