package com.withwon.employee.viewgrant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentViewGrant;
import com.withwon.domain.incident.IncidentViewGrantRepository;
import com.withwon.domain.incident.ViewGrantRequestInvalidException;
import com.withwon.employee.viewgrant.dto.ViewGrantRequest;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ViewGrantServiceTest {

    private static final long INCIDENT_ID = 1L;
    private static final long ME = 9L;

    private IncidentViewGrantRepository grants;
    private Employee assignee;
    private ViewGrantService service;

    @BeforeEach
    void setUp() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        grants = mock(IncidentViewGrantRepository.class);
        service = new ViewGrantService(incidents, grants, new ObjectMapper());
        Incident incident = mock(Incident.class);
        assignee = mock(Employee.class);
        when(assignee.getId()).thenReturn(8L);
        when(incident.getAssignedEmployee()).thenReturn(assignee);
        when(incidents.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
        when(grants.save(any(IncidentViewGrant.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static ViewGrantRequest request(List<String> scope, LocalDate viewUntil, String reason) {
        return new ViewGrantRequest(scope, viewUntil, reason);
    }

    private static ViewGrantRequest valid() {
        return request(List.of("서류", "분석 결과"), LocalDate.now().plusDays(7), "유사 사건 참고");
    }

    @Test
    void 승인_시각은_요청_5초_뒤로_저장한다() {
        var response = service.request(ME, INCIDENT_ID, valid());

        var saved = ArgumentCaptor.forClass(IncidentViewGrant.class);
        verify(grants).save(saved.capture());
        var grant = saved.getValue();
        assertThat(Duration.between(grant.getRequestedAt(), grant.getApprovedAt())).isEqualTo(Duration.ofSeconds(5));
        assertThat(grant.getEmployeeId()).isEqualTo(ME);
        assertThat(grant.getIncidentId()).isEqualTo(INCIDENT_ID);
        assertThat(grant.getScope()).isEqualTo("[\"서류\",\"분석 결과\"]");
        assertThat(response.approvedAt()).isEqualTo(grant.getApprovedAt());
        assertThat(response.viewUntil()).isEqualTo(LocalDate.now().plusDays(7));
    }

    @Test
    void 종료일이_오늘이어도_요청할_수_있다() {
        service.request(ME, INCIDENT_ID, request(List.of("서류"), LocalDate.now(), "유사 사건 참고"));

        verify(grants).save(any(IncidentViewGrant.class));
    }

    @Test
    void 내_담당_사건은_요청할_수_없다() {
        when(assignee.getId()).thenReturn(ME);

        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, valid()))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
        verify(grants, never()).save(any());
    }

    @Test
    void 사건이_없으면_404이다() {
        assertThatThrownBy(() -> service.request(ME, 99L, valid()))
                .isInstanceOf(IncidentNotFoundException.class);
    }

    @Test
    void 열람_자료가_비었거나_없으면_거절한다() {
        var until = LocalDate.now().plusDays(1);
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, request(List.of(), until, "사유")))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, request(null, until, "사유")))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
    }

    @Test
    void 사유가_공백이거나_없으면_거절한다() {
        var until = LocalDate.now().plusDays(1);
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, request(List.of("서류"), until, "  ")))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, request(List.of("서류"), until, null)))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
    }

    @Test
    void 종료일이_어제이거나_없으면_거절한다() {
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID,
                request(List.of("서류"), LocalDate.now().minusDays(1), "사유")))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
        assertThatThrownBy(() -> service.request(ME, INCIDENT_ID, request(List.of("서류"), null, "사유")))
                .isInstanceOf(ViewGrantRequestInvalidException.class);
        verify(grants, never()).save(any());
    }
}
