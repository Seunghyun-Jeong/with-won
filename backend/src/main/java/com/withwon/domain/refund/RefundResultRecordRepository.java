package com.withwon.domain.refund;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RefundResultRecordRepository extends JpaRepository<RefundResultRecord, Long> {

    List<RefundResultRecord> findAllByIncident_IdOrderByVersionNoDesc(Long incidentId);

    // EMP-27: 계좌별 upsert 대상을 찾는다(전달된 계좌만 갱신, 미전달 계좌는 그대로 둔다).
    Optional<RefundResultRecord> findByIncident_IdAndFraudBankCodeAndFraudAccountNumber(
            Long incidentId, String fraudBankCode, String fraudAccountNumber);
}
