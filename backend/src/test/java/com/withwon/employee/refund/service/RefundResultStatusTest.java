package com.withwon.employee.refund.service;

import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.refund.controller.RefundResultItem;
import com.withwon.employee.refund.controller.RegisterRefundResultsRequest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefundResultStatusTest {

    @Test
    void allAccountResultsConfirmRefundWithoutClaimingPayment() {
        runRegistration(BigDecimal.valueOf(100), false);
    }

    @Test
    void zeroRefundEndsProcedureWithoutRefundedStatus() {
        runRegistration(BigDecimal.ZERO, true);
    }

    private void runRegistration(BigDecimal amount, boolean terminal) {
        EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
        TransactionRepository transactions = mock(TransactionRepository.class);
        RefundResultRecordRepository results = mock(RefundResultRecordRepository.class);
        ApplicationRepository applications = mock(ApplicationRepository.class);
        RefundCompletionService completion = mock(RefundCompletionService.class);
        EntityManager em = mock(EntityManager.class);
        RefundResultService service = new RefundResultService(access, transactions, results, applications, completion, em);
        Incident incident = mock(Incident.class);
        Application refund = new Application(incident, "REFUND", "FSS_SUBMITTED");
        RefundResultRecord saved = mock(RefundResultRecord.class);
        OutgoingTransactionProjection transaction = mock(OutgoingTransactionProjection.class);
        when(incident.getId()).thenReturn(10L);
        when(incident.getVersion()).thenReturn(3L);
        when(access.getAssignedIncident(7L, 10L)).thenReturn(incident);
        when(applications.findAllByIncident_IdOrderByIdAsc(10L)).thenReturn(List.of(refund));
        when(transactions.findConfirmed(10L)).thenReturn(List.of(transaction));
        when(transaction.getCounterpartyBank()).thenReturn("001");
        when(transaction.getCounterpartyAccount()).thenReturn("1234");
        when(transaction.getAmount()).thenReturn(BigDecimal.valueOf(200));
        when(results.findByIncident_IdAndFraudBankCodeAndFraudAccountNumber(10L, "001", "1234"))
                .thenReturn(Optional.of(saved));
        when(results.findAllByIncident_IdOrderByVersionNoDesc(10L)).thenReturn(List.of(saved));
        when(saved.getRefundAmount()).thenReturn(amount);
        when(completion.isCompleted(10L)).thenReturn(true);

        var response = service.register(7L, 10L, new RegisterRefundResultsRequest(
                List.of(new RefundResultItem("001", "1234", amount, LocalDate.of(2026, 12, 7))), 3L));

        assertTrue(response.completed());
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        assertEquals(terminal, refund.isTerminal());
        if (terminal) verify(incident).close(any());
        else verify(incident, never()).close(any());
    }
}
