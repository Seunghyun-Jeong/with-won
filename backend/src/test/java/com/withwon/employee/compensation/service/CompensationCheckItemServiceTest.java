package com.withwon.employee.compensation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.MaskLabelStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CompensationCheckItemServiceTest {

    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final ApplicationFormVersionRepository formVersions = mock(ApplicationFormVersionRepository.class);
    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final CompJudgeService judge = mock(CompJudgeService.class);
    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
    private final CompensationCheckItemService service = new CompensationCheckItemService(
            applications, formVersions, access, mock(IncidentRepository.class), mock(TransactionRepository.class),
            mock(AnalysisQueryService.class), mock(MaskLabelStore.class), judge, objectMapper);

    @Test
    void 고객_답은_compensationForm_answers에서_읽고_최상위_키는_읽지_않는다() {
        givenTopFormData("""
                {"FT_NO_LOCK":"YES",
                 "compensationForm":{"schemaVersion":"v1","answers":[
                   {"itemCode":"FT_SMISHING_LINK","answer":"YES"},
                   {"itemCode":"FT_GAVE_ID","answer":"NA"}]}}""");

        var response = service.get(3L, 20L);

        assertEquals(Map.of("FT_SMISHING_LINK", "YES", "FT_GAVE_ID", "NA"), response.customerAnswers());
    }

    @Test
    void compensationForm이_없으면_답이_없다() {
        givenTopFormData("{\"applicationReason\":\"x\"}");

        assertEquals(Map.of(), service.get(3L, 20L).customerAnswers());
    }

    private void givenTopFormData(String formData) {
        Application application = mock(Application.class);
        Incident incident = mock(Incident.class);
        when(application.getIncident()).thenReturn(incident);
        when(incident.getId()).thenReturn(11L);
        when(incident.getCustomer()).thenReturn(mock(com.withwon.domain.customer.Customer.class));
        when(applications.findById(20L)).thenReturn(Optional.of(application));
        when(access.getAssignedIncident(3L, 11L)).thenReturn(incident);
        var version = mock(ApplicationFormVersion.class);
        when(version.getFormData()).thenReturn(formData);
        when(formVersions.findTopByApplication_IdOrderByVersionNoDesc(20L)).thenReturn(Optional.of(version));
        when(judge.judge(any(), any(), any(), any(), any(), any()))
                .thenReturn(new CompJudgeService.Result(List.of(), List.of()));
    }
}
