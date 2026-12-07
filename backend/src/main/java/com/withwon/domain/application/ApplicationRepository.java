package com.withwon.domain.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    List<Application> findAllByIncident_IdOrderByIdAsc(Long incidentId);

    List<Application> findAllByIncident_IdInOrderByIdAsc(Collection<Long> incidentIds);
    List<Application> findAllByIncident_Customer_IdAndIncident_IdInOrderByIdAsc(Long customerId, List<Long> incidentIds);

    void deleteAllByIncident_Id(Long incidentId);

    List<Application> findAllBySubmitKey(String submitKey);

    Optional<Application> findByIdAndIncident_Id(Long id, Long incidentId);

    List<Application> findAllByIdInAndIncident_Id(List<Long> ids, Long incidentId);
}
