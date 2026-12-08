package com.withwon.employee.supplement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.notification.NotificationRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.employee.supplement.controller.CreateSupplementRequestRequest;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SupplementRequestServiceTest {

    private static final long INCIDENT_ID = 1L;
    private static final long EMPLOYEE_ID = 9L;

    @Test
    void 발송하면_요청한_직원_id가_보완_요청에_저장된다() {
        EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
        ApplicationRepository applications = mock(ApplicationRepository.class);
        SupplementRequestRepository requests = mock(SupplementRequestRepository.class);
        Incident incident = mock(Incident.class);
        Application application = mock(Application.class);
        when(incident.getVersion()).thenReturn(3L);
        when(incident.getCustomer()).thenReturn(mock(Customer.class));
        when(access.getAssignedIncident(EMPLOYEE_ID, INCIDENT_ID)).thenReturn(incident);
        when(application.getApplicationType()).thenReturn("REFUND");
        when(applications.findAllByIdInAndIncident_Id(anyList(), anyLong())).thenReturn(List.of(application));
        when(requests.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var service = new SupplementRequestService(access, applications, requests,
                mock(NotificationRepository.class), new ObjectMapper(), mock(EntityManager.class));

        service.create(EMPLOYEE_ID, INCIDENT_ID, new CreateSupplementRequestRequest(
                List.of(5L), "환급 서류 보완 요청", "통장 사본을 올려 주세요.", List.of("통장 사본"), null, 3L), "key-1");

        var saved = ArgumentCaptor.forClass(SupplementRequest.class);
        verify(requests).save(saved.capture());
        assertThat(saved.getValue().getEmployeeId()).isEqualTo(EMPLOYEE_ID);
    }
}
