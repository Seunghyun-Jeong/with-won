package com.withwon.employee.result.service;

import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.TransactionRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApplicationProgressServiceTest {

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final RefundCompletionService refundCompletion = mock(RefundCompletionService.class);
    private final RefundResultRecordRepository refundResults = mock(RefundResultRecordRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private ApplicationProgressService service;
    private Incident incident;

    @BeforeEach
    void setUp() {
        service = new ApplicationProgressService(access, applications, decisions, refundCompletion,
                refundResults, transactions, accounts, em);
        incident = mock(Incident.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getVersion()).thenReturn(3L);
        when(access.getAssignedIncident(7L, 10L)).thenReturn(incident);
    }

    @Test
    void refundNeedsPositiveConfirmedAmountBeforeCompletion() {
        Application refund = new Application(incident, "REFUND", "REFUND_CONFIRMED");
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(refund));
        when(refundCompletion.isCompleted(10L)).thenReturn(true);
        RefundResultRecord record = mock(RefundResultRecord.class);
        when(refundResults.findAllByIncident_IdOrderByVersionNoDesc(10L)).thenReturn(List.of(record));
        when(record.getRefundAmount()).thenReturn(BigDecimal.ZERO);

        assertThrows(ReviewStateConflictException.class, () -> service.completeRefund(7L, 10L, 3L));
        assertEquals("REFUND_CONFIRMED", refund.getStatus());

        when(record.getRefundAmount()).thenReturn(BigDecimal.valueOf(100));
        service.completeRefund(7L, 10L, 3L);
        assertEquals("REFUNDED", refund.getStatus());
        verify(incident).close(any());
    }

    @Test
    void payoutCreditsAccountOnlyAfterQueue() {
        Application compensation = new Application(incident, "COMPENSATION", "APPROVED");
        when(applications.findById(4L)).thenReturn(Optional.of(compensation));
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(compensation));
        Decision decision = mock(Decision.class);
        Account account = mock(Account.class);
        BankTransaction deposit = mock(BankTransaction.class);
        when(decisions.findAllByApplication_IdOrderByVersionNoDesc(4L)).thenReturn(List.of(decision));
        when(decision.getDecisionType()).thenReturn(Decision.TYPE_APPROVE);
        when(decision.getId()).thenReturn(8L);
        when(decision.getPayoutAccount()).thenReturn(account);
        when(decision.getAmount()).thenReturn(BigDecimal.valueOf(500));
        when(account.isActive()).thenReturn(true);
        when(transactions.save(any(BankTransaction.class))).thenReturn(deposit);

        assertThrows(ReviewStateConflictException.class, () -> service.completePayout(7L, 4L, 3L));
        service.queuePayout(7L, 4L, 3L);
        assertEquals("PAYOUT_PENDING", compensation.getStatus());
        verify(account, never()).credit(any());

        service.completePayout(7L, 4L, 3L);
        assertEquals("COMPLETED", compensation.getStatus());
        verify(account).credit(BigDecimal.valueOf(500));
        verify(incident).close(any());
    }
}
