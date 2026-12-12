package com.withwon.domain.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AiJobRepository extends JpaRepository<AiJob, Long> {

    boolean existsByRequestKey(String requestKey);

    Optional<AiJob> findByRequestKey(String requestKey);

    List<AiJob> findAllByStatusOrderByIdAsc(JobStatus status);

    boolean existsByIncidentIdAndJobTypeAndStatusIn(Long incidentId, JobType jobType, Collection<JobStatus> statuses);

    List<AiJob> findAllByIncidentIdAndJobTypeIn(Long incidentId, Collection<JobType> jobTypes);

    List<AiJob> findAllByIncidentIdInAndJobTypeIn(Collection<Long> incidentIds, Collection<JobType> jobTypes);

    List<AiJob> findAllByRequestKeyIn(Collection<String> requestKeys);

    boolean existsByIncidentIdAndJobTypeAndIdGreaterThan(Long incidentId, JobType jobType, Long id);

    List<AiJob> findAllByIncidentIdAndJobTypeAndStatusOrderByIdAsc(Long incidentId, JobType jobType, JobStatus status);

    /** 작업을 선점한다(claim). 바뀐 행이 1이면 내가 가져간 것이다(다른 워커가 먼저 가져갔으면 0). */
    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.RUNNING, j.startedAt = :now "
            + "where j.id = :id and j.status = com.withwon.domain.ai.JobStatus.QUEUED")
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** FAILED 작업을 처음 상태로 되살린다(조건부라 다른 상태는 0). call_history는 이어 붙이려고 남긴다. */
    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.QUEUED, j.retryCount = 0, j.errorCode = null, "
            + "j.resultData = null, j.startedAt = null, j.finishedAt = null "
            + "where j.id = :id and j.status = com.withwon.domain.ai.JobStatus.FAILED")
    int requeueFailed(@Param("id") Long id);

    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.QUEUED, j.startedAt = null "
            + "where j.status = com.withwon.domain.ai.JobStatus.RUNNING")
    int requeueRunning();

    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.QUEUED, j.startedAt = null "
            + "where j.id in :ids and j.status = com.withwon.domain.ai.JobStatus.RUNNING")
    int requeueRunning(@Param("ids") Collection<Long> ids);

    /**
     * 비슷한 사례 고르기(SIMILAR)를 자동으로 만들 사건. 자율배상 신청이 있고, 필요한 분석 종류(neededTypes)마다 성공(DONE)한 작업이 있고,
     * SIMILAR 작업이 상태와 상관없이 하나도 없는 사건이다. 판정 계산 없이 쿼리 하나로 좁혀야 폴러가 1초마다 불러도 부담이 없다.
     * neededCount는 neededTypes의 개수다.
     */
    @Query("select distinct a.incident.id from Application a "
            + "where a.applicationType = 'COMPENSATION' and "
            + "(select count(distinct j.jobType) from AiJob j where j.incidentId = a.incident.id "
            + "and j.jobType in :neededTypes and j.status = com.withwon.domain.ai.JobStatus.DONE) = :neededCount and "
            + "not exists (select 1 from AiJob s where s.incidentId = a.incident.id "
            + "and s.jobType = com.withwon.domain.ai.JobType.SIMILAR) "
            + "order by a.incident.id")
    List<Long> findIncidentsReadyForSimilar(@Param("neededTypes") Collection<JobType> neededTypes,
            @Param("neededCount") long neededCount);
}
