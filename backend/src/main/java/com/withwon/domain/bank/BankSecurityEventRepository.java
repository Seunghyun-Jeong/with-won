package com.withwon.domain.bank;

import java.util.List;
import org.springframework.data.repository.Repository;

/** 고객의 모의 은행 내부 기록 조회(직원-20, 명세 EMP-05 bankSecurityEvents). 담당자가 수정하는 행이 아니라 조회만 한다. */
public interface BankSecurityEventRepository extends Repository<BankSecurityEvent, Long> {

    List<BankSecurityEvent> findAllByCustomerIdOrderByOccurredAtAsc(Long customerId);
}
