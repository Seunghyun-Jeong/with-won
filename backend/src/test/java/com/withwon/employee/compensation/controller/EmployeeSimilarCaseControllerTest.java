package com.withwon.employee.compensation.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.withwon.auth.AuthConfig;
import com.withwon.auth.AuthErrorResponseWriter;
import com.withwon.auth.AuthSessionService;
import com.withwon.auth.AuthSessionService.SessionPrincipal;
import com.withwon.auth.JwtAccessDeniedHandler;
import com.withwon.auth.JwtAuthenticationEntryPoint;
import com.withwon.auth.JwtAuthenticationFilter;
import com.withwon.auth.SecurityConfig;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.employee.compensation.service.CompJudgeService.Status;
import com.withwon.employee.compensation.service.SimilarCaseBasisMissingException;
import com.withwon.employee.compensation.service.SimilarCaseComparer.CaseView;
import com.withwon.employee.compensation.service.SimilarCaseComparer.DiffItem;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Group;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Item;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Stats;
import com.withwon.employee.compensation.service.SimilarCaseService;
import com.withwon.employee.compensation.service.SimilarCaseService.SimilarCases;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(EmployeeSimilarCaseController.class)
@Import({EmployeeSimilarCaseControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class})
class EmployeeSimilarCaseControllerTest {

    private static final String URL = "/api/v1/employee/incidents/1/similar-cases";
    private static final String EMPLOYEE = "Bearer employee-token";
    private static final String CUSTOMER = "Bearer customer-token";

    /** 인증 필터가 체인 밖에서 한 번 더 도는 것을 막는다(EmployeeAnalysisControllerTest와 같은 이유). */
    @TestConfiguration
    static class FilterOnlyInChain {
        @Bean
        FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
            FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setEnabled(false);
            return registration;
        }
    }

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private AuthSessionService sessions;
    @MockitoBean
    private SimilarCaseService service;

    @BeforeEach
    void tokens() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(7L, "EMPLOYEE"));
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(8L, "CUSTOMER"));
    }

    @Test
    void 토큰이_없으면_401_고객이면_403() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void 조회는_직원_id를_서비스에_넘기고_사례와_통계를_JSON으로_준다() throws Exception {
        var item = new Item("FT_NO_LOCK", "휴대폰 잠금 없음", Status.APPLIES);
        var diff = new DiffItem("FT_PW_MEMO", "계좌번호와 계좌 비밀번호를 저장(메모)", Status.NOT_APPLIES, Status.APPLIES);
        var one = new CaseView(10L, new BigDecimal("40.00"), null, 2, 3, new BigDecimal("0.6667"), List.of(item), List.of(diff));
        when(service.find(7L, 1L)).thenReturn(new SimilarCases(1L, Group.NORMAL, List.of(one),
                new Stats(1, new BigDecimal("40.00"), new BigDecimal("40.00"), new BigDecimal("40.00"))));

        mvc.perform(get(URL).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").value(1))
                .andExpect(jsonPath("$.group").value("NORMAL"))
                .andExpect(jsonPath("$.cases[0].incidentId").value(10))
                .andExpect(jsonPath("$.cases[0].matchRatio").value(0.6667))
                .andExpect(jsonPath("$.cases[0].sameItems[0].code").value("FT_NO_LOCK"))
                .andExpect(jsonPath("$.cases[0].differentItems[0].otherStatus").value("APPLIES"))
                .andExpect(jsonPath("$.stats.median").value(40.00));
    }

    @Test
    void 후보가_없으면_사례는_빈_목록이고_통계는_null() throws Exception {
        when(service.find(7L, 1L)).thenReturn(new SimilarCases(1L, Group.EXCLUDED, List.of(), null));

        mvc.perform(get(URL).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cases.length()").value(0))
                .andExpect(jsonPath("$.stats").doesNotExist());
    }

    @Test
    void 비교할_점검_결과가_없으면_409() throws Exception {
        when(service.find(7L, 1L)).thenThrow(new SimilarCaseBasisMissingException("자율배상 점검 결과가 아직 없어 비슷한 사례를 찾을 수 없습니다."));

        mvc.perform(get(URL).header("Authorization", EMPLOYEE)).andExpect(status().isConflict());
    }

    @Test
    void 담당이_아니면_403() throws Exception {
        when(service.find(7L, 1L)).thenThrow(new IncidentNotAssignedException());

        mvc.perform(get(URL).header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());
    }
}
