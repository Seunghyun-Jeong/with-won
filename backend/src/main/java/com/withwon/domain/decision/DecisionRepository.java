package com.withwon.domain.decision;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    Optional<Decision> findByRequestKey(String requestKey);

    List<Decision> findAllByApplication_IdOrderByVersionNoDesc(Long applicationId);

    List<Decision> findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(Long incidentId);
}
