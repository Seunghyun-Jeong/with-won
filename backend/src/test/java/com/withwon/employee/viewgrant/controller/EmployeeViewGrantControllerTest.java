package com.withwon.employee.viewgrant.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.withwon.domain.incident.ViewGrantRequestInvalidException;
import com.withwon.employee.viewgrant.dto.ViewGrantResponse;
import com.withwon.employee.viewgrant.service.ViewGrantService;
import java.time.LocalDate;
import java.time.LocalDateTime;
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

@WebMvcTest(EmployeeViewGrantController.class)
@Import({EmployeeViewGrantControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class,
        JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class,
        AuthErrorResponseWriter.class, EmployeeViewGrantErrors.class})
class EmployeeViewGrantControllerTest {

    private static final String URL = "/api/v1/employee/incidents/1/view-grants";
    private static final String BODY = """
            {"scope": ["서류", "분석 결과"], "viewUntil": "2026-12-31", "reason": "유사 사건 참고"}""";

    // 시큐리티 체인 밖에서 JWT 필터가 한 번 더 돌지 않게 한다(EmployeeAnalysisControllerTest와 같은 이유).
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
    private ViewGrantService service;

    @BeforeEach
    void tokens() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(7L, "EMPLOYEE"));
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(8L, "CUSTOMER"));
    }

    @Test
    void 직원이_아니면_401과_403이다() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).header("Authorization", "Bearer customer-token")
                .contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void 요청하면_승인_시각과_종료일을_준다() throws Exception {
        when(service.request(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(1L), any()))
                .thenReturn(new ViewGrantResponse(5L, LocalDateTime.of(2026, 12, 9, 10, 0, 0), LocalDateTime.of(2026, 12, 9, 10, 0, 5), LocalDate.of(2026, 12, 31)));

        mvc.perform(post(URL).header("Authorization", "Bearer employee-token")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grantId").value(5))
                .andExpect(jsonPath("$.requestedAt").value("2026-12-09T10:00:00"))
                .andExpect(jsonPath("$.approvedAt").value("2026-12-09T10:00:05"))
                .andExpect(jsonPath("$.viewUntil").value("2026-12-31"));
    }

    @Test
    void 값이_틀리면_400과_이유_문구를_본문에_준다() throws Exception {
        when(service.request(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(1L), any()))
                .thenThrow(new ViewGrantRequestInvalidException("내가 담당하는 사건은 열람 권한을 요청할 수 없습니다."));

        mvc.perform(post(URL).header("Authorization", "Bearer employee-token")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VIEW_GRANT_REQUEST_INVALID"))
                .andExpect(jsonPath("$.message").value("내가 담당하는 사건은 열람 권한을 요청할 수 없습니다."));
    }
}
