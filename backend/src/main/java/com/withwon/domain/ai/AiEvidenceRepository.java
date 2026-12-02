package com.withwon.domain.ai;

import com.withwon.domain.evidence.EvidenceVersion;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** AI 작업이 서류 버전을 찾는 조회들. 서류 쪽 리포지토리는 팀원 파일이라 AI 작업이 쓰는 쿼리만 여기에 둔다. */
public interface AiEvidenceRepository extends Repository<EvidenceVersion, Long> {

    /**
     * 추출 대기(PENDING)인 지원 형식 서류 버전 가운데 READ 작업이 아직 없고 그 사건에 동의 행(consentType)이 있는 것(request_key {readKeyPrefix}{id}).
     * READ가 원본을 CLOVA로 보내서, 동의가 없는 사건의 서류는 동의가 생길 때까지 만들지 않는다.
     */
    @Query("select v.id from EvidenceVersion v where v.extractionStatus = :extractionStatus and v.mimeType in :mimeTypes "
            + "and not exists (select 1 from AiJob j where j.requestKey = concat(:readKeyPrefix, cast(v.id as string))) "
            + "and exists (select 1 from ApplicationConsent c where c.incident.id = v.evidenceFile.incident.id "
            + "and c.consentType = :consentType) "
            + "order by v.id")
    List<Long> findPendingWithConsentWithoutReadJob(@Param("extractionStatus") String extractionStatus,
            @Param("mimeTypes") Collection<String> mimeTypes,
            @Param("readKeyPrefix") String readKeyPrefix,
            @Param("consentType") String consentType);

    /** 같은 사건에서 같은 파일(sha256)을 이미 읽은 서류 버전(READ가 끝난 것) 가운데 가장 먼저 읽은 것. 다시 읽지 않고 그 결과를 복사하는 데 쓴다. */
    Optional<EvidenceVersion> findFirstByEvidenceFile_Incident_IdAndSha256AndExtractionStatusAndIdNotOrderByIdAsc(
            Long incidentId, String sha256, String extractionStatus, Long excludedId);

    boolean existsByEvidenceFile_Incident_IdAndExtractionStatusAndMimeTypeIn(
            Long incidentId, String extractionStatus, Collection<String> mimeTypes);

    /** 사건의 서류 파일마다 가장 최근 버전 */
    @Query("select v from EvidenceVersion v join fetch v.evidenceFile f where f.incident.id = :incidentId "
            + "and v.versionNo = (select max(v2.versionNo) from EvidenceVersion v2 where v2.evidenceFile = f) "
            + "order by v.id")
    List<EvidenceVersion> findLatestVersions(@Param("incidentId") Long incidentId);

    /** 사건의 모든 서류 버전(옛 버전 포함). 옛 버전의 AI 결과를 서류 파일에 이을 때 쓴다. */
    @Query("select v from EvidenceVersion v join fetch v.evidenceFile f where f.incident.id = :incidentId order by v.id")
    List<EvidenceVersion> findAllVersions(@Param("incidentId") Long incidentId);
}
