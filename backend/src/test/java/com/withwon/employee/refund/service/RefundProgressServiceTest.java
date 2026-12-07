package com.withwon.employee.refund.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewStateConflictException;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
    private final RefundProgressService service = new RefundProgressService(access, applications, histories, transactions, em);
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
}
