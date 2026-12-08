package com.withwon.domain.application;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface ApplicationFormVersionRepository extends JpaRepository<ApplicationFormVersion, Long> {

    Optional<ApplicationFormVersion> findTopByApplication_IdOrderByVersionNoDesc(Long applicationId);

    Optional<ApplicationFormVersion> findByIdAndApplication_Id(Long id, Long applicationId);

    @Query("""
            select version from ApplicationFormVersion version
            where version.application.incident.customer.id = :customerId
              and version.submittedAt is not null
              and version.versionType in ('SUBMITTED', 'CONFIRMED')
            order by version.submittedAt desc, version.id desc
            """)
    List<ApplicationFormVersion> findRecentCustomerSubmissions(Long customerId, Pageable pageable);

    @Query("""
            select version from ApplicationFormVersion version
            where version.id = :versionId and version.application.incident.customer.id = :customerId
              and version.submittedAt is not null
              and version.versionType in ('SUBMITTED', 'CONFIRMED')
            """)
    Optional<ApplicationFormVersion> findCustomerSubmission(Long customerId, Long versionId);

    List<ApplicationFormVersion> findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(
            Long incidentId);

    long countByIdInAndApplication_Incident_IdAndApplication_Incident_Customer_Id(
            Collection<Long> ids, Long incidentId, Long customerId);
}
