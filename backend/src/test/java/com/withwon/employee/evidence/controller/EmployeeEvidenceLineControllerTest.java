package com.withwon.employee.evidence.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.employee.evidence.service.EmployeeEvidenceLineService;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceLine;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 시큐리티 설정까지 붙여 권한과 상태 코드, 응답 모양을 확인한다(서비스와 토큰 확인만 mock). */
@WebMvcTest(EmployeeEvidenceLineController.class)
@Import({EmployeeEvidenceLineControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class,
        JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class,
        AuthErrorResponseWriter.class})
class EmployeeEvidenceLineControllerTest {

    private static final String BASE = "/api/v1/employee/incidents/1/evidence-versions/5";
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
    private EmployeeEvidenceLineService service;

    @BeforeEach
    void tokens() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(7L, "EMPLOYEE"));
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(8L, "CUSTOMER"));
    }

    @Test
    void 토큰이_없으면_401_고객_토큰이면_403() throws Exception {
        mvc.perform(get(BASE + "/lines?seq=1")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/pages/1").header("Authorization", "Bearer customer-token")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void 담당자가_아니면_403() throws Exception {
        when(service.lines(7L, 1L, 5L, List.of(15))).thenThrow(new IncidentNotAssignedException());
        when(service.pagePng(7L, 1L, 5L, 1)).thenThrow(new IncidentNotAssignedException());

        mvc.perform(get(BASE + "/lines?seq=15").header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/pages/1").header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());
    }

    @Test
    void 쪽_그림은_사본이_없으면_409와_MASKED_COPY_NOT_READY_코드() throws Exception {
        when(service.pagePng(7L, 1L, 5L, 1)).thenThrow(new MaskedCopyNotReadyException(MaskedCopyNotReadyException.Reason.READING));

        mvc.perform(get(BASE + "/pages/1").header("Authorization", EMPLOYEE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MASKED_COPY_NOT_READY"));
    }

    @Test
    void 사건에_속하지_않은_서류_버전이면_404() throws Exception {
        when(service.lines(7L, 1L, 5L, List.of(15))).thenThrow(new EvidenceNotFoundException());
        when(service.pagePng(7L, 1L, 5L, 1)).thenThrow(new EvidenceNotFoundException());

        mvc.perform(get(BASE + "/lines?seq=15").header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/pages/1").header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());
    }

    @Test
    void 줄_조회는_seq를_여러_개_받아_쪽_bbox_글을_준다() throws Exception {
        when(service.lines(7L, 1L, 5L, List.of(15, 16))).thenReturn(new EmployeeEvidenceLineService.Lines(3L, "application/pdf",
                List.of(new EvidenceLine(15, 2, new Bbox(0.1, 0.2, 0.3, 0.04), "송금 1,000,000원"))));

        mvc.perform(get(BASE + "/lines?seq=15&seq=16").header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evidenceFileId").value(3))
                .andExpect(jsonPath("$.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].seq").value(15))
                .andExpect(jsonPath("$.lines[0].page").value(2))
                .andExpect(jsonPath("$.lines[0].bbox.x").value(0.1))
                .andExpect(jsonPath("$.lines[0].bbox.h").value(0.04))
                .andExpect(jsonPath("$.lines[0].text").value("송금 1,000,000원"));
    }

    @Test
    void 쪽_그림은_image_png로_준다() throws Exception {
        when(service.pagePng(7L, 1L, 5L, 2)).thenReturn(new byte[] {1, 2, 3});

        mvc.perform(get(BASE + "/pages/2").header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(new byte[] {1, 2, 3}));
    }
}
