package com.withwon.domain.evidence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EvidenceFileRepository extends JpaRepository<EvidenceFile, Long> {

    List<EvidenceFile> findAllByIncident_Customer_IdOrderByCreatedAtDesc(Long customerId);

    List<EvidenceFile> findAllByIncident_IdAndIncident_Customer_IdOrderByCreatedAtDesc(
            Long incidentId, Long customerId);

    Optional<EvidenceFile> findByIdAndIncident_IdAndIncident_Customer_Id(
            Long id, Long incidentId, Long customerId);

    boolean existsByIncident_IdAndDocumentType(Long incidentId, String documentType);

    @Query("""
            select f.documentType as documentType, v.originalName as originalName
            from EvidenceVersion v join v.evidenceFile f
            where f.incident.id = :incidentId and f.documentType in (:documentTypes)
              and v.versionNo = (
                  select max(other.versionNo) from EvidenceVersion other where other.evidenceFile = f
              )
            """)
    List<AttachedDocument> findLatestAttachedDocuments(@Param("incidentId") Long incidentId,
                                                        @Param("documentTypes") List<String> documentTypes);

    interface AttachedDocument {
        String getDocumentType();
        String getOriginalName();
    }

    Optional<EvidenceFile> findByIdAndIncident_Id(Long id, Long incidentId);
}
