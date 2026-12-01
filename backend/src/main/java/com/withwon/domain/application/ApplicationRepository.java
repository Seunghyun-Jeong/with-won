package com.withwon.domain.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    List<Application> findAllByIncident_IdOrderByIdAsc(Long incidentId);

    void deleteAllByIncident_Id(Long incidentId);

    List<Application> findAllBySubmitKey(String submitKey);

    Optional<Application> findByIdAndIncident_Id(Long id, Long incidentId);

    List<Application> findAllByIdInAndIncident_Id(List<Long> ids, Long incidentId);
}
