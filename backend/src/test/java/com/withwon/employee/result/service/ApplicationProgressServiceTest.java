package com.withwon.employee.result.service;

import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.TransactionRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApplicationProgressServiceTest {

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final StatusHistoryRepository histories = mock(StatusHistoryRepository.class);
    private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
    private final EntityManager em = mock(EntityManager.class);
    private ApplicationProgressService service;
    private Incident incident;

    @BeforeEach
    void setUp() {
        service = new ApplicationProgressService(access, applications, decisions, transactions, accounts, histories, transactionTemplate, em);
        // 모의 응답 처리는 건마다 트랜잭션을 연다. 단위 테스트에서는 콜백을 바로 실행한다.
        doAnswer(invocation -> {
            invocation.<java.util.function.Consumer<org.springframework.transaction.TransactionStatus>>getArgument(0).accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        incident = mock(Incident.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getVersion()).thenReturn(3L);
        when(access.getAssignedIncident(7L, 10L)).thenReturn(incident);
    }

    @Test
    void employeeCompletesRefundAfterBranchPaymentReportArrivesEvenWithStaleScreenVersion() {
        Application refund = new Application(incident, "REFUND", "BRANCH_PAID");
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(refund));

        var response = service.completeRefund(7L, 10L, 999L);

        assertEquals("REFUNDED", refund.getStatus());
        assertEquals("REFUNDED", response.applicationStatus());
        verify(incident).close(any());
    }

    @Test
    void refundCannotBeCompletedBeforeBranchPaymentReportArrives() {
        Application refund = new Application(incident, "REFUND", "REFUND_CONFIRMED");
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(refund));

        assertThrows(ReviewStateConflictException.class, () -> service.completeRefund(7L, 10L, 3L));
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
    }

    @Test
    void compensationFollowsBranchNoticeThenPaymentReceiptThenEmployeeClosure() {
        Application compensation = new Application(incident, "COMPENSATION", "APPROVED");
        when(applications.findById(4L)).thenReturn(Optional.of(compensation));
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(compensation));
        Decision decision = mock(Decision.class);
        Account account = mock(Account.class);
        when(decisions.findAllByApplication_IdOrderByVersionNoDesc(4L)).thenReturn(List.of(decision));
        when(decision.getDecisionType()).thenReturn(Decision.TYPE_APPROVE);
        when(decision.getId()).thenReturn(8L);
        when(decision.getPayoutAccount()).thenReturn(account);
        when(decision.getAmount()).thenReturn(BigDecimal.valueOf(500));
        when(account.isActive()).thenReturn(true);
        when(transactions.save(any(BankTransaction.class))).thenReturn(mock(BankTransaction.class));

        // 1) 통지 전에는 종료할 수 없다.
        assertThrows(ReviewStateConflictException.class, () -> service.completePayout(7L, 4L, 3L));

        // 2) 영업점 지급 통지: 상태만 바뀌고 아직 입금은 없다.
        service.queuePayout(7L, 4L, 3L);
        assertEquals("PAYOUT_PENDING", compensation.getStatus());
        verify(account, never()).credit(any());

        // 3) 지급 완료 결과를 받기 전에는 종료할 수 없다.
        assertThrows(ReviewStateConflictException.class, () -> service.completePayout(7L, 4L, 3L));

        // 4) 영업점 지급 완료 수신(모의): 이때 입금하고, 신청 상태는 담당자 종료 전까지 그대로다.
        when(applications.findCompensationsDueForBranchPayment(5L)).thenReturn(List.of(4L));
        service.receiveDuePayouts(5L);
        verify(account).credit(BigDecimal.valueOf(500));
        // 통지 이력 1건 + 지급 완료 수신 이력 1건
        verify(histories, times(2)).save(any(StatusHistory.class));
        assertEquals("PAYOUT_PENDING", compensation.getStatus());

        // 5) 절차 종료: 화면 version이 낡았어도 수신 완료 상태면 종료한다.
        when(histories.existsByApplicationIdAndEventType(4L, ApplicationProgressService.COMPENSATION_BRANCH_PAID)).thenReturn(true);
        service.completePayout(7L, 4L, 999L);
        assertEquals("COMPLETED", compensation.getStatus());
        verify(incident).close(any());
    }

    @Test
    void paymentReceiptIsNotProcessedTwice() {
        Application compensation = new Application(incident, "COMPENSATION", "PAYOUT_PENDING");
        when(applications.findById(4L)).thenReturn(Optional.of(compensation));
        when(applications.findCompensationsDueForBranchPayment(5L)).thenReturn(List.of(4L));
        when(histories.existsByApplicationIdAndEventType(4L, ApplicationProgressService.COMPENSATION_BRANCH_PAID)).thenReturn(true);

        service.receiveDuePayouts(5L);

        verify(transactions, never()).save(any(BankTransaction.class));
    }
}
