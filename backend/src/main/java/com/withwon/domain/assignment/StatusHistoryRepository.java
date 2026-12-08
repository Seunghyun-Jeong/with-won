package com.withwon.domain.assignment;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StatusHistoryRepository extends JpaRepository<StatusHistory, Long> {
    boolean existsByApplicationIdAndEventType(Long applicationId, String eventType);
}
