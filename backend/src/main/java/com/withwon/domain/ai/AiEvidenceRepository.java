package com.withwon.domain.ai;

import com.withwon.domain.evidence.EvidenceVersion;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/** AI 작업이 서류 버전을 찾는 조회들. 서류 쪽 리포지토리는 팀원 파일이라 AI 작업이 쓰는 쿼리만 여기에 둔다. */
public interface AiEvidenceRepository extends Repository<EvidenceVersion, Long> {

    /** 추출 대기(PENDING)인 지원 형식 서류 버전 가운데 READ 작업이 아직 없는 것(request_key {readKeyPrefix}{id}) */
    @Query("select v.id from EvidenceVersion v where v.extractionStatus = :extractionStatus and v.mimeType in :mimeTypes "
            + "and not exists (select 1 from AiJob j where j.requestKey = concat(:readKeyPrefix, cast(v.id as string))) "
            + "order by v.id")
    List<Long> findPendingWithoutReadJob(@Param("extractionStatus") String extractionStatus,
            @Param("mimeTypes") Collection<String> mimeTypes,
            @Param("readKeyPrefix") String readKeyPrefix);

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
