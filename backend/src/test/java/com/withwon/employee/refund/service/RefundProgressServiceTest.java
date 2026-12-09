package com.withwon.employee.refund.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefundProgressServiceTest {

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final StatusHistoryRepository histories = mock(StatusHistoryRepository.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final EntityManager em = mock(EntityManager.class);
    private final RefundResultRecordRepository refundResults = mock(RefundResultRecordRepository.class);
    private final TransactionRepository bankTransactions = mock(TransactionRepository.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final RefundProgressService service = new RefundProgressService(access, applications, histories, transactions, em,
            refundResults, bankTransactions, accounts);
    private final Incident incident = mock(Incident.class);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void 준비() {
        when(incident.getId()).thenReturn(10L);
        when(incident.getVersion()).thenReturn(3L);
        when(access.getAssignedIncident(7L, 10L)).thenReturn(incident);
        when(em.getReference(Employee.class, 7L)).thenReturn(mock(Employee.class));
        // 트랜잭션 없이 콜백만 바로 실행한다.
        doAnswer(invocation -> {
            invocation.getArgument(0, Consumer.class).accept(mock(TransactionStatus.class));
            return null;
        }).when(transactions).executeWithoutResult(any());
    }

    private Application refund(String status) {
        Application application = new Application(incident, "REFUND", status);
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(application));
        return application;
    }

    @Test
    void 금감원_환급_결정을_받은_뒤_영업점에_통지하면_통지_시각을_이력에_남긴다() {
        Application refund = refund("REFUND_CONFIRMED");

        var response = service.notifyBranch(7L, 10L, 3L);

        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        assertEquals("REFUND_CONFIRMED", response.applicationStatus());
        ArgumentCaptor<StatusHistory> history = ArgumentCaptor.forClass(StatusHistory.class);
        verify(histories).save(history.capture());
        assertEquals("REFUND_BRANCH_NOTICE", history.getValue().getEventType());
    }

    @Test
    void 금감원_결정_전에는_영업점에_통지할_수_없다() {
        refund("FSS_SUBMITTED");
        assertThrows(ReviewStateConflictException.class, () -> service.notifyBranch(7L, 10L, 3L));
        verify(histories, never()).save(any());
    }

    @Test
    void 영업점_통지를_두_번_보낼_수_없다() {
        Application refund = refund("REFUND_CONFIRMED");
        when(histories.existsByApplicationIdAndEventType(refund.getId(), "REFUND_BRANCH_NOTICE")).thenReturn(true);
        assertThrows(ReviewStateConflictException.class, () -> service.notifyBranch(7L, 10L, 3L));
        verify(histories, never()).save(any());
    }

    @Test
    void 사건_버전이_다르면_통지하지_않는다() {
        Application refund = refund("REFUND_CONFIRMED");
        assertThrows(IncidentVersionConflictException.class, () -> service.notifyBranch(7L, 10L, 2L));
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
    }

    @Test
    void 시간이_지난_건은_금감원_결정과_영업점_지급_결과_수신으로_넘어가고_이력에는_직원이_없다() {
        Application submitted = new Application(incident, "REFUND", "FSS_SUBMITTED");
        Application notified = new Application(incident, "REFUND", "REFUND_CONFIRMED");
        when(applications.findRefundsDueForFssDecision(5)).thenReturn(List.of(1L));
        when(applications.findRefundsDueForBranchPayment(5)).thenReturn(List.of(2L));
        when(applications.findById(1L)).thenReturn(Optional.of(submitted));
        when(applications.findById(2L)).thenReturn(Optional.of(notified));
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(notified));

        service.advanceDue(5);

        assertEquals("REFUND_CONFIRMED", submitted.getStatus());
        assertEquals("BRANCH_PAID", notified.getStatus());
        verify(incident, never()).close(any());
        ArgumentCaptor<StatusHistory> history = ArgumentCaptor.forClass(StatusHistory.class);
        verify(histories, org.mockito.Mockito.times(2)).save(history.capture());
        history.getAllValues().forEach(saved -> assertNull(saved.getEmployee()));
    }

    @Test
    void 조회_뒤_다른_곳에서_상태가_바뀌었으면_건너뛴다() {
        // 다른 파드가 먼저 넘겼거나, 직원이 결정을 정정해 심사 중으로 되돌린 경우다.
        Application revised = new Application(incident, "REFUND", "REVIEW");
        when(applications.findRefundsDueForFssDecision(5)).thenReturn(List.of(1L));
        when(applications.findRefundsDueForBranchPayment(5)).thenReturn(List.of());
        when(applications.findById(1L)).thenReturn(Optional.of(revised));

        service.advanceDue(5);

        assertEquals("REVIEW", revised.getStatus());
        verify(histories, never()).save(any());
    }

    @Test
    void 한_건이_실패해도_다음_건은_처리한다() {
        Application second = new Application(incident, "REFUND", "FSS_SUBMITTED");
        when(applications.findRefundsDueForFssDecision(5)).thenReturn(List.of(1L, 2L));
        when(applications.findRefundsDueForBranchPayment(5)).thenReturn(List.of());
        when(applications.findById(1L)).thenThrow(new IllegalStateException("DB 오류"));
        when(applications.findById(2L)).thenReturn(Optional.of(second));

        service.advanceDue(5);

        assertEquals("REFUND_CONFIRMED", second.getStatus());
    }

    @Test
    void 금감원_결정을_받으면_계좌별_환급액을_확정_피해액의_정해진_비율로_저장한다() {
        Application submitted = new Application(incident, "REFUND", "FSS_SUBMITTED");
        Employee assignee = mock(Employee.class);
        when(assignee.getId()).thenReturn(7L);
        when(incident.getAssignedEmployee()).thenReturn(assignee);
        when(applications.findRefundsDueForFssDecision(5)).thenReturn(List.of(1L));
        when(applications.findRefundsDueForBranchPayment(5)).thenReturn(List.of());
        when(applications.findById(1L)).thenReturn(Optional.of(submitted));
        // 같은 계좌로 간 두 거래는 합쳐서 한 계좌의 피해액으로 본다: 7,000,000 + 600,005 = 7,600,005원 → 30%는 2,280,001원(원 미만 버림)
        OutgoingTransactionProjection first = tx("011", "0898494294537", 7_000_000);
        OutgoingTransactionProjection second = tx("011", "0898494294537", 600_005);
        when(bankTransactions.findConfirmed(10L)).thenReturn(List.of(first, second));
        when(refundResults.findByIncident_IdAndFraudBankCodeAndFraudAccountNumber(10L, "011", "0898494294537")).thenReturn(Optional.empty());

        service.advanceDue(5);

        assertEquals("REFUND_CONFIRMED", submitted.getStatus());
        ArgumentCaptor<RefundResultRecord> saved = ArgumentCaptor.forClass(RefundResultRecord.class);
        verify(refundResults).save(saved.capture());
        assertEquals(0, BigDecimal.valueOf(2_280_001).compareTo(saved.getValue().getRefundAmount()));
    }

    private static OutgoingTransactionProjection tx(String bank, String account, long amount) {
        OutgoingTransactionProjection tx = mock(OutgoingTransactionProjection.class);
        when(tx.getCounterpartyBank()).thenReturn(bank);
        when(tx.getCounterpartyAccount()).thenReturn(account);
        when(tx.getAmount()).thenReturn(BigDecimal.valueOf(amount));
        return tx;
    }

    private Application dueForBranchPayment(long refundTotalFirst, long refundTotalSecond) {
        Application notified = new Application(incident, "REFUND", "REFUND_CONFIRMED");
        ReflectionTestUtils.setField(notified, "id", 2L);
        when(applications.findRefundsDueForBranchPayment(5)).thenReturn(List.of(2L));
        when(applications.findById(2L)).thenReturn(Optional.of(notified));
        RefundResultRecord first = mock(RefundResultRecord.class);
        when(first.getRefundAmount()).thenReturn(BigDecimal.valueOf(refundTotalFirst));
        RefundResultRecord second = mock(RefundResultRecord.class);
        when(second.getRefundAmount()).thenReturn(BigDecimal.valueOf(refundTotalSecond));
        when(refundResults.findAllByIncident_IdOrderByVersionNoDesc(10L)).thenReturn(List.of(first, second));
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(5L);
        when(incident.getCustomer()).thenReturn(customer);
        return notified;
    }

    private Account payoutAccount(boolean active) {
        Account account = mock(Account.class);
        when(account.isActive()).thenReturn(active);
        when(accounts.findFirstByCustomer_IdAndActiveTrueOrderByIdAsc(5L)).thenReturn(Optional.of(account));
        return account;
    }

    @Test
    void 영업점_지급_결과를_받으면_계좌별_환급액_합계를_고객_계좌에_입금한다() {
        Application notified = dueForBranchPayment(3_000, 1_500);
        Account account = payoutAccount(true);

        service.advanceDue(5);

        assertEquals("BRANCH_PAID", notified.getStatus());
        verify(em).refresh(account, LockModeType.PESSIMISTIC_WRITE);
        ArgumentCaptor<BankTransaction> saved = ArgumentCaptor.forClass(BankTransaction.class);
        verify(bankTransactions).save(saved.capture());
        assertEquals(0, BigDecimal.valueOf(4_500).compareTo(saved.getValue().getAmount()));
        assertEquals(BankTransaction.TYPE_REFUND_PAYOUT, saved.getValue().getTransactionType());
        assertEquals(2L, saved.getValue().getApplicationId());
        verify(account).credit(BigDecimal.valueOf(4_500));
    }

    @Test
    void 이미_환급_입금이_있으면_다시_입금하지_않고_지급_결과만_받는다() {
        Application notified = dueForBranchPayment(3_000, 1_500);
        Account account = payoutAccount(true);
        when(bankTransactions.existsByApplicationId(2L)).thenReturn(true);

        service.advanceDue(5);

        assertEquals("BRANCH_PAID", notified.getStatus());
        verify(bankTransactions, never()).save(any());
        verify(account, never()).credit(any());
    }

    @Test
    void 환급액_합계가_0원이면_입금하지_않고_지급_결과만_받는다() {
        Application notified = dueForBranchPayment(0, 0);
        Account account = payoutAccount(true);

        service.advanceDue(5);

        assertEquals("BRANCH_PAID", notified.getStatus());
        verify(bankTransactions, never()).save(any());
        verify(account, never()).credit(any());
    }

    @Test
    void 입금_계좌가_비활성이면_입금하지_않고_지급_결과도_받지_않는다() {
        Application notified = dueForBranchPayment(3_000, 1_500);
        Account account = payoutAccount(false);

        service.advanceDue(5);

        assertEquals("REFUND_CONFIRMED", notified.getStatus());
        verify(bankTransactions, never()).save(any());
        verify(account, never()).credit(any());
    }

    @Test
    void 입금_가능한_활성_계좌가_없으면_지급_결과를_받지_않는다() {
        Application notified = dueForBranchPayment(3_000, 1_500);

        service.advanceDue(5);

        assertEquals("REFUND_CONFIRMED", notified.getStatus());
        verify(bankTransactions, never()).save(any());
    }
}
