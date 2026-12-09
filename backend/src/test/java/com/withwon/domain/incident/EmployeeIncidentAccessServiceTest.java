package com.withwon.domain.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.employee.Employee;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EmployeeIncidentAccessServiceTest {

    private static final long INCIDENT_ID = 1L;
    private static final long ME = 9L;

    private IncidentViewGrantRepository grants;
    private Employee assignee;
    private EmployeeIncidentAccessService service;

    @BeforeEach
    void setUp() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        grants = mock(IncidentViewGrantRepository.class);
        service = new EmployeeIncidentAccessService(incidents, grants);
        Incident incident = mock(Incident.class);
        assignee = mock(Employee.class);
        when(incident.getAssignedEmployee()).thenReturn(assignee);
        when(incidents.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
    }

    private void grantRequestedAt(LocalDateTime requestedAt, LocalDate viewUntil) {
        var grant = new IncidentViewGrant(INCIDENT_ID, ME, "[\"서류\"]", "유사 사건 참고", viewUntil, requestedAt);
        when(grants.findAllByIncidentIdAndEmployeeId(INCIDENT_ID, ME)).thenReturn(List.of(grant));
    }

    @Test
    void 담당자는_열람_권한_없이도_연다() {
        when(assignee.getId()).thenReturn(ME);

        assertThat(service.getViewableIncident(ME, INCIDENT_ID)).isNotNull();
    }

    @Test
    void 담당자도_아니고_열람_권한도_없으면_403이다() {
        when(assignee.getId()).thenReturn(8L);
        when(grants.findAllByIncidentIdAndEmployeeId(INCIDENT_ID, ME)).thenReturn(List.of());

        assertThatThrownBy(() -> service.getViewableIncident(ME, INCIDENT_ID))
                .isInstanceOf(IncidentNotAssignedException.class);
    }

    @Test
    void 승인_시각_전에는_열람할_수_없다() {
        when(assignee.getId()).thenReturn(8L);
        grantRequestedAt(LocalDateTime.now(), LocalDate.now().plusDays(7));

        assertThatThrownBy(() -> service.getViewableIncident(ME, INCIDENT_ID))
                .isInstanceOf(IncidentNotAssignedException.class);
    }

    @Test
    void 승인_시각이_지나고_종료일_전이면_열람할_수_있다() {
        when(assignee.getId()).thenReturn(8L);
        grantRequestedAt(LocalDateTime.now().minusSeconds(6), LocalDate.now().plusDays(7));

        assertThat(service.getViewableIncident(ME, INCIDENT_ID)).isNotNull();
    }

    @Test
    void 종료일이_오늘이면_열람할_수_있다() {
        when(assignee.getId()).thenReturn(8L);
        grantRequestedAt(LocalDateTime.now().minusSeconds(6), LocalDate.now());

        assertThat(service.getViewableIncident(ME, INCIDENT_ID)).isNotNull();
    }

    @Test
    void 종료일이_지나면_열람할_수_없다() {
        when(assignee.getId()).thenReturn(8L);
        grantRequestedAt(LocalDateTime.now().minusDays(3), LocalDate.now().minusDays(1));

        assertThatThrownBy(() -> service.getViewableIncident(ME, INCIDENT_ID))
                .isInstanceOf(IncidentNotAssignedException.class);
    }

    @Test
    void 열람_권한이_있어도_담당자_확인은_통과하지_못한다() {
        when(assignee.getId()).thenReturn(8L);
        grantRequestedAt(LocalDateTime.now().minusSeconds(6), LocalDate.now().plusDays(7));

        assertThatThrownBy(() -> service.getAssignedIncident(ME, INCIDENT_ID))
                .isInstanceOf(IncidentNotAssignedException.class);
    }

    @Test
    void 사건이_없으면_404이다() {
        assertThatThrownBy(() -> service.getViewableIncident(ME, 99L))
                .isInstanceOf(IncidentNotFoundException.class);
    }
}
