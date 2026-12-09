package com.withwon.employee.evidence.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.withwon.domain.evidence.MaskedCopyNotReadyException;
import com.withwon.employee.evidence.service.EmployeeEvidenceAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(EmployeeEvidenceController.class)
@Import({EmployeeEvidenceControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class,
        JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class,
        AuthErrorResponseWriter.class})
class EmployeeEvidenceControllerTest {

    private static final String CONTENT = "/api/v1/employee/incidents/1/evidences/3/content";
    private static final String EMPLOYEE = "Bearer employee-token";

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
    private EmployeeEvidenceAccessService service;

    @BeforeEach
    void setUp() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(9L, "EMPLOYEE"));
    }

    @Test
    void original을_주지_않으면_사본을_요청한다() throws Exception {
        when(service.load(eq(9L), eq(1L), eq(3L), any(), anyBoolean())).thenReturn(
                new EmployeeEvidenceAccessService.DownloadedEvidence(new ByteArrayResource(new byte[3]), "image/png", "masked_a.jpg", 3));

        mvc.perform(get(CONTENT).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"));

        verify(service).load(9L, 1L, 3L, null, false);
    }

    @Test
    void original이_true이면_원본을_요청한다() throws Exception {
        when(service.load(eq(9L), eq(1L), eq(3L), any(), anyBoolean())).thenReturn(
                new EmployeeEvidenceAccessService.DownloadedEvidence(new ByteArrayResource(new byte[3]), "image/jpeg", "a.jpg", 3));

        mvc.perform(get(CONTENT).param("original", "true").header("Authorization", EMPLOYEE))
                .andExpect(status().isOk());

        verify(service).load(9L, 1L, 3L, null, true);
    }

    @Test
    void 사본이_없으면_409와_MASKED_COPY_NOT_READY_코드() throws Exception {
        when(service.load(eq(9L), eq(1L), eq(3L), any(), anyBoolean())).thenThrow(new MaskedCopyNotReadyException(MaskedCopyNotReadyException.Reason.READING));

        mvc.perform(get(CONTENT).header("Authorization", EMPLOYEE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MASKED_COPY_NOT_READY"))
                .andExpect(jsonPath("$.reason").value("READING"));
    }
}
