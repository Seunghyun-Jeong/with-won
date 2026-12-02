package com.withwon.domain.compensation;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompensationCalculationRepository extends JpaRepository<CompensationCalculation, Long> {

    Optional<CompensationCalculation> findTopByApplication_IdOrderByVersionNoDesc(Long applicationId);
}
