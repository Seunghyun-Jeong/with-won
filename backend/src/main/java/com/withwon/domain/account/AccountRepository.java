package com.withwon.domain.account;

import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {

    // 자율배상 지급 계좌와 환급 입금 계좌를 함께 정하는 규칙. 서버가 고객의 활성 계좌 중 가장 먼저 만든 계좌로 정한다(계좌 선택 화면이 없어 임시로 둔 정책).
    Optional<Account> findFirstByCustomer_IdAndActiveTrueOrderByIdAsc(Long customerId);

    List<Account> findAllByCustomer_IdAndActiveTrueOrderByIdAsc(Long customerId);
}
