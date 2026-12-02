package com.withwon.domain.bank;

import java.util.List;
import org.springframework.data.repository.Repository;

/** 고객의 모의 은행 내부 기록 조회(직원-20, 명세 EMP-05 bankSecurityEvents). */
public interface BankSecurityEventRepository extends Repository<BankSecurityEvent, Long> {

    List<BankSecurityEvent> findAllByCustomerIdOrderByOccurredAtAsc(Long customerId);
}
