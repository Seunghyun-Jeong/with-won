package com.withwon.employee.refund.service;

import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewStateConflictException;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefundResultStatusTest {

    @Test
    void 계좌별_자료_기록은_환급_신청_상태를_바꾸지_않는다() {
        Application refund = runRegistration("REFUND_CONFIRMED", BigDecimal.valueOf(100));
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        assertFalse(refund.isTerminal());
    }

    @Test
    void 환급금이_0원이어도_영업점_결과_전에는_종료되지_않는다() {
        Application refund = runRegistration("REFUND_CONFIRMED", BigDecimal.ZERO);
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        assertFalse(refund.isTerminal());
    }

    @Test
    void 금감원_결정_전에는_환급_결과를_등록할_수_없다() {
        for (String status : List.of("REVIEW", "FSS_SUBMITTED")) {
            assertThrows(ReviewStateConflictException.class, () -> runRegistration(status, BigDecimal.valueOf(100)), status);
        }
    }

    private Application runRegistration(String startStatus, BigDecimal amount) {
        EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
        TransactionRepository transactions = mock(TransactionRepository.class);
        RefundResultRecordRepository results = mock(RefundResultRecordRepository.class);
        ApplicationRepository applications = mock(ApplicationRepository.class);
        RefundCompletionService completion = mock(RefundCompletionService.class);
        EntityManager em = mock(EntityManager.class);
        RefundResultService service = new RefundResultService(access, transactions, results, applications, completion, em);
        Incident incident = mock(Incident.class);
        Application refund = new Application(incident, "REFUND", startStatus);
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
        return refund;
    }
}
