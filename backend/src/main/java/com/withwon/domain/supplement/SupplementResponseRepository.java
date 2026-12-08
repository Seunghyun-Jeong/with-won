package com.withwon.domain.supplement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SupplementResponseRepository extends JpaRepository<SupplementResponse, Long> {

    Optional<SupplementResponse> findByRequestKey(String requestKey);

    List<SupplementResponse> findAllBySupplementRequest_IdInOrderBySubmittedAtAsc(Collection<Long> requestIds);
}
