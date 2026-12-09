package com.withwon.employee.incident.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.transaction.IncidentDamageProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.incident.dto.EmployeeIncidentListItemResponse;
import com.withwon.integration.ai.service.AnalysisQueryService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class EmployeeIncidentServiceListTest {

    private static final LocalDateTime SUBMITTED = LocalDateTime.of(2026, 12, 1, 9, 30);

    private IncidentRepository incidents;
    private ApplicationRepository applications;
    private TransactionRepository transactions;
    private AnalysisQueryService analysis;
    private EmployeeIncidentService service;

    @BeforeEach
    void setUp() {
        EmployeeRepository employees = mock(EmployeeRepository.class);
        incidents = mock(IncidentRepository.class);
        applications = mock(ApplicationRepository.class);
        transactions = mock(TransactionRepository.class);
        analysis = mock(AnalysisQueryService.class);
        service = new EmployeeIncidentService(employees, incidents, applications,
                mock(SupplementRequestRepository.class), mock(AmendmentRequestRepository.class),
                mock(ApplicationFormVersionRepository.class), mock(ApplicationReviewRepository.class),
                mock(AiAnalysisVersionRepository.class), mock(RefundResultRecordRepository.class),
                mock(AuditLogRepository.class), transactions, analysis,
                mock(com.withwon.domain.supplement.SupplementResponseRepository.class),
                mock(com.withwon.domain.evidence.EvidenceVersionRepository.class),
                mock(com.withwon.domain.decision.DecisionRepository.class),
                mock(com.withwon.domain.assignment.StatusHistoryRepository.class),
                new com.fasterxml.jackson.databind.ObjectMapper(),
                mock(com.withwon.domain.incident.EmployeeIncidentAccessService.class));
        when(employees.findById(9L)).thenReturn(java.util.Optional.of(mock(Employee.class)));
    }

    private static Incident incident(long id) {
        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(id);
        when(incident.getSubmittedAt()).thenReturn(SUBMITTED);
        return incident;
    }

    private static Application application(Incident incident, String type, String status) {
        Application application = mock(Application.class);
        when(application.getIncident()).thenReturn(incident);
        when(application.getApplicationType()).thenReturn(type);
        when(application.getStatus()).thenReturn(status);
        return application;
    }

    private static IncidentDamageProjection damage(long incidentId, String amount) {
        IncidentDamageProjection row = mock(IncidentDamageProjection.class);
        when(row.getIncidentId()).thenReturn(incidentId);
        when(row.getTotalAmount()).thenReturn(new BigDecimal(amount));
        return row;
    }

    private EmployeeIncidentListItemResponse itemOf(List<EmployeeIncidentListItemResponse> items, long id) {
        return items.stream().filter(i -> i.incidentId() == id).findFirst().orElseThrow();
    }

    @Test
    void 사건이_여럿이어도_목록_단위로_조회하고_해당_사건에_매핑한다() {
        Incident first = incident(1L);
        Incident second = incident(2L);
        PageRequest pageable = PageRequest.of(0, 20);
        when(incidents.search(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(first, second), pageable, 2));
        // thenReturn 인자 안에서 다른 목을 스텁하면 Mockito가 거부해서 미리 만든다.
        var firstDamage = damage(1L, "1234000");
        var rows = List.of(application(first, "REFUND", "FSS_SUBMITTED"),
                application(first, "COMPENSATION", "UNDER_REVIEW"), application(second, "REFUND", "SUBMITTED"));
        when(transactions.sumSelectedOutgoingByIncident(List.of(1L, 2L))).thenReturn(List.of(firstDamage));
        when(applications.findAllByIncident_IdInOrderByIdAsc(List.of(1L, 2L))).thenReturn(rows);
        when(analysis.analysisStatuses(List.of(1L, 2L)))
                .thenReturn(Map.of(1L, AnalysisStatus.DONE, 2L, AnalysisStatus.PENDING));
        when(analysis.fraudTypes(List.of(1L, 2L))).thenReturn(Map.of(1L, FraudType.AGENCY_IMPERSONATION));

        var items = service.search(9L, null, null, null, null, null, null, null, pageable).content();

        verify(transactions, times(1)).sumSelectedOutgoingByIncident(any());
        verify(applications, times(1)).findAllByIncident_IdInOrderByIdAsc(any());
        verify(analysis, times(1)).analysisStatuses(any());
        verify(analysis, times(1)).fraudTypes(List.of(1L, 2L));
        var one = itemOf(items, 1L);
        assertThat(one.damageAmount()).isEqualByComparingTo("1234000");
        assertThat(one.analysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(one.fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(one.submittedAt()).isEqualTo(SUBMITTED);
        assertThat(one.applications()).extracting("applicationType", "status")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("REFUND", "FSS_SUBMITTED"),
                        org.assertj.core.groups.Tuple.tuple("COMPENSATION", "UNDER_REVIEW"));
        var two = itemOf(items, 2L);
        assertThat(two.damageAmount()).isNull();
        assertThat(two.analysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(two.fraudType()).isNull();
        assertThat(two.applications()).hasSize(1);
    }

    @Test
    void 빈_페이지면_목록_단위_조회를_부르지_않는다() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(incidents.search(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        service.search(9L, null, null, null, null, null, null, null, pageable);

        verify(transactions, never()).sumSelectedOutgoingByIncident(any());
        verify(applications, never()).findAllByIncident_IdInOrderByIdAsc(any());
        verify(analysis, never()).analysisStatuses(any());
        verify(analysis, never()).fraudTypes(any());
    }

    @Test
    void 고객명은_첫_글자만_남기고_가린다() {
        Incident withCustomer = incident(3L);
        var customer = mock(com.withwon.domain.customer.Customer.class);
        when(customer.getName()).thenReturn("김철수");
        when(withCustomer.getCustomer()).thenReturn(customer);
        Incident withoutCustomer = incident(4L);
        PageRequest pageable = PageRequest.of(0, 20);
        when(incidents.search(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(withCustomer, withoutCustomer), pageable, 2));

        var items = service.search(9L, null, null, null, null, null, null, null, pageable).content();

        assertThat(itemOf(items, 3L).customerMaskedName()).isEqualTo("김○○");
        assertThat(itemOf(items, 4L).customerMaskedName()).isNull();
    }
}
