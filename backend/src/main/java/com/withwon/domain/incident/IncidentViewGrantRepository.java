package com.withwon.domain.incident;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidentViewGrantRepository extends JpaRepository<IncidentViewGrant, Long> {

    List<IncidentViewGrant> findAllByIncidentIdAndEmployeeId(Long incidentId, Long employeeId);
}
