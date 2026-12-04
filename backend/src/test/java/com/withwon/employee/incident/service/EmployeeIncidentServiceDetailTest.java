package com.withwon.employee.incident.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.incident.dto.EmployeeIncidentDetailResponse;
import com.withwon.integration.ai.service.AnalysisQueryService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EmployeeIncidentServiceDetailTest {

    private static final long INCIDENT_ID = 1L;
    private static final long ME = 9L;

    private TransactionRepository transactions;
    private Incident incident;
    private Employee assignee;
    private EmployeeIncidentService service;

    @BeforeEach
    void setUp() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        transactions = mock(TransactionRepository.class);
        service = new EmployeeIncidentService(mock(EmployeeRepository.class), incidents,
                mock(ApplicationRepository.class), mock(SupplementRequestRepository.class),
                mock(AmendmentRequestRepository.class), mock(ApplicationFormVersionRepository.class),
                mock(ApplicationReviewRepository.class), mock(AiAnalysisVersionRepository.class),
                mock(RefundResultRecordRepository.class), mock(AuditLogRepository.class),
                transactions, mock(AnalysisQueryService.class));
        incident = mock(Incident.class);
        assignee = mock(Employee.class);
        when(incident.getAssignedEmployee()).thenReturn(assignee);
        when(incident.getCustomer()).thenReturn(mock(Customer.class));
        when(incidents.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
    }

    private static OutgoingTransactionProjection tx(String amount) {
        OutgoingTransactionProjection row = mock(OutgoingTransactionProjection.class);
        when(row.getAmount()).thenReturn(new BigDecimal(amount));
        return row;
    }

    private EmployeeIncidentDetailResponse detail() {
        return service.getDetail(INCIDENT_ID, ME, Set.of(), null, null, null);
    }

    @Test
    void 담당자면_신청과_확정_피해액_합계와_건수를_채운다() {
        when(assignee.getId()).thenReturn(ME);
        var a = tx("1000000.50");
        var b = tx("234000");
        var c = tx("1000000.50");
        when(transactions.findSelectedOutgoing(INCIDENT_ID)).thenReturn(List.of(a, b, c));
        when(transactions.findConfirmed(INCIDENT_ID)).thenReturn(List.of(a));

        var summary = detail().damageSummary();

        assertThat(summary.claimedAmount()).isEqualByComparingTo("2234001.00");
        assertThat(summary.claimedCount()).isEqualTo(3);
        assertThat(summary.confirmedAmount()).isEqualByComparingTo("1000000.50");
        assertThat(summary.confirmedCount()).isEqualTo(1);
    }

    @Test
    void 거래가_없으면_0원_0건이다() {
        when(assignee.getId()).thenReturn(ME);
        when(transactions.findSelectedOutgoing(INCIDENT_ID)).thenReturn(List.of());
        when(transactions.findConfirmed(INCIDENT_ID)).thenReturn(List.of());

        var summary = detail().damageSummary();

        assertThat(summary.claimedAmount()).isEqualByComparingTo("0");
        assertThat(summary.claimedCount()).isZero();
        assertThat(summary.confirmedAmount()).isEqualByComparingTo("0");
        assertThat(summary.confirmedCount()).isZero();
    }

    @Test
    void 담당자가_아니면_피해액은_null이고_거래를_조회하지_않는다() {
        when(assignee.getId()).thenReturn(ME + 1);

        assertThat(detail().damageSummary()).isNull();

        verify(transactions, never()).findSelectedOutgoing(any());
        verify(transactions, never()).findConfirmed(any());
    }
}
