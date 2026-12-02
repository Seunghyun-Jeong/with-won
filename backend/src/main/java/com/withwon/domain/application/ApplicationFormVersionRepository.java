package com.withwon.domain.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface ApplicationFormVersionRepository extends JpaRepository<ApplicationFormVersion, Long> {

    Optional<ApplicationFormVersion> findTopByApplication_IdOrderByVersionNoDesc(Long applicationId);

    Optional<ApplicationFormVersion> findByIdAndApplication_Id(Long id, Long applicationId);

    List<ApplicationFormVersion> findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(
            Long incidentId);

    long countByIdInAndApplication_Incident_IdAndApplication_Incident_Customer_Id(
            Collection<Long> ids, Long incidentId, Long customerId);
}
