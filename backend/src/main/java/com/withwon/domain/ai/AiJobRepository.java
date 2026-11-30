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

    Optional<AiJob> findFirstByStatusOrderByIdAsc(JobStatus status);

    boolean existsByIncidentIdAndJobTypeAndStatusIn(Long incidentId, JobType jobType, Collection<JobStatus> statuses);

    List<AiJob> findAllByIncidentIdAndJobTypeAndStatusOrderByIdAsc(Long incidentId, JobType jobType, JobStatus status);

    /** 작업을 선점한다(claim). 바뀐 행이 1이면 내가 가져간 것이다(다른 워커가 먼저 가져갔으면 0). */
    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.RUNNING, j.startedAt = :now "
            + "where j.id = :id and j.status = com.withwon.domain.ai.JobStatus.QUEUED")
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Modifying
    @Query("update AiJob j set j.status = com.withwon.domain.ai.JobStatus.QUEUED, j.startedAt = null "
            + "where j.status = com.withwon.domain.ai.JobStatus.RUNNING")
    int requeueRunning();
}
