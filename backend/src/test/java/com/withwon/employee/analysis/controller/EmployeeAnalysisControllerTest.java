package com.withwon.employee.analysis.controller;

import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiJobNotFoundException;
import com.withwon.domain.ai.AiJobNotRetryableException;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Job;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Event;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Summary;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Version;
import com.withwon.employee.analysis.service.EmployeeAnalysisService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 시큐리티 설정까지 붙여(AuthConfig는 AuthErrorResponseWriter가 쓰는 ObjectMapper 때문에 필요) @PreAuthorize와 상태 코드, 응답 JSON 구조를 확인한다(서비스와 토큰 확인만 mock). */
@WebMvcTest(EmployeeAnalysisController.class)
@Import({EmployeeAnalysisControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class})
class EmployeeAnalysisControllerTest {

    private static final String ANALYSIS = "/api/v1/employee/incidents/1/analysis";
    private static final String RETRY = "/api/v1/employee/jobs/20/retry";
    private static final String EMPLOYEE = "Bearer employee-token";
    private static final String CUSTOMER = "Bearer customer-token";

    /**
     * JwtAuthenticationFilter는 Filter 빈이라 MockMvc가 시큐리티 체인과 별도로 한 번 더 등록한다. 체인 밖에서 먼저 돌면 인증이 체인 안에서 지워지고
     * 체인 안의 것은 이미 거친 요청이라 건너뛰므로(OncePerRequestFilter), 체인 안에서만 돌게 따로 등록하지 않는다.
     */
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
    private EmployeeAnalysisService service;

    @BeforeEach
    void tokens() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(7L, "EMPLOYEE"));
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(8L, "CUSTOMER"));
    }

    @Test
    void 토큰이_없으면_두_API_모두_401() throws Exception {
        mvc.perform(get(ANALYSIS)).andExpect(status().isUnauthorized());
        mvc.perform(post(RETRY)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void 고객_토큰이면_두_API_모두_403() throws Exception {
        mvc.perform(get(ANALYSIS).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        mvc.perform(post(RETRY).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void 조회는_직원_id를_서비스에_넘기고_명세_필드대로_JSON_본문을_준다() throws Exception {
        LocalDateTime at = LocalDateTime.of(2026, 11, 30, 10, 0);
        var timelineJob = new Job(20, JobType.TIMELINE, null, JobStatus.FAILED, "LLM_FORMAT",
                "다시 요청해도 AI 응답 형식이 올바르지 않습니다.", 0, at);
        var readJob = new Job(7, JobType.READ, 3L, JobStatus.FAILED, "READ_ERROR", "텍스트 추출 중 오류가 발생했습니다.", 3, at);
        var event = new Event(1, 5, at, "MINUTE", "이체함", false, "{\"quotes\":[{\"seq\":3}]}");
        when(service.get(7L, 1L, null)).thenReturn(new IncidentAnalysisResponse(
                List.of(timelineJob, readJob),
                List.of(new Version(6, 7, 13, JobType.SUMMARY, at, false), new Version(5, 6, 12, JobType.TIMELINE, at, true)),
                new Summary(6, "{\"type\":\"SUMMARY\"}"),
                List.of(event)));

        mvc.perform(get(ANALYSIS).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").doesNotExist())
                .andExpect(jsonPath("$.analyses").doesNotExist())
                .andExpect(jsonPath("$.reads").doesNotExist())
                .andExpect(jsonPath("$.jobs.length()").value(2))
                .andExpect(jsonPath("$.jobs[0].jobType").value("TIMELINE"))
                .andExpect(jsonPath("$.jobs[0]", hasKey("evidenceVersionId")))
                .andExpect(jsonPath("$.jobs[0].evidenceVersionId").value((Object) null))
                .andExpect(jsonPath("$.jobs[0].jobStatus").value("FAILED"))
                .andExpect(jsonPath("$.jobs[0].errorCode").value("LLM_FORMAT"))
                .andExpect(jsonPath("$.jobs[0].failureReason").value("다시 요청해도 AI 응답 형식이 올바르지 않습니다."))
                .andExpect(jsonPath("$.jobs[0].finishedAt").value("2026-11-30T10:00:00"))
                .andExpect(jsonPath("$.jobs[1].jobType").value("READ"))
                .andExpect(jsonPath("$.jobs[1].evidenceVersionId").value(3))
                .andExpect(jsonPath("$.jobs[1].retryCount").value(3))
                .andExpect(jsonPath("$.versions[0].analysisVersionId").value(6))
                .andExpect(jsonPath("$.versions[0].jobType").value("SUMMARY"))
                .andExpect(jsonPath("$.versions[0].outdated").value(false))
                .andExpect(jsonPath("$.versions[1].versionNo").value(6))
                .andExpect(jsonPath("$.versions[1].jobId").value(12))
                .andExpect(jsonPath("$.versions[1].outdated").value(true))
                .andExpect(jsonPath("$.summary.analysisVersionId").value(6))
                .andExpect(jsonPath("$.summary.data.type").value("SUMMARY"))
                .andExpect(jsonPath("$.events[0].analysisVersionId").value(5))
                .andExpect(jsonPath("$.events[0].timePrecision").value("MINUTE"))
                .andExpect(jsonPath("$.events[0].evidenceData.quotes[0].seq").value(3));
        verify(service).get(7L, 1L, null);
    }

    @Test
    void 요약이_없으면_summary는_null이고_events는_빈_배열이다() throws Exception {
        when(service.get(7L, 1L, null)).thenReturn(new IncidentAnalysisResponse(List.of(), List.of(), null, List.of()));

        mvc.perform(get(ANALYSIS).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value((Object) null))
                .andExpect(jsonPath("$.events.length()").value(0));
    }

    @Test
    void versionId_쿼리를_서비스에_넘긴다() throws Exception {
        when(service.get(7L, 1L, 5L)).thenReturn(new IncidentAnalysisResponse(List.of(), List.of(), null, List.of()));

        mvc.perform(get(ANALYSIS).param("versionId", "5").header("Authorization", EMPLOYEE)).andExpect(status().isOk());
        verify(service).get(7L, 1L, 5L);
    }

    @Test
    void 조회_오류는_404_403으로_응답한다() throws Exception {
        doThrow(new IncidentNotFoundException()).when(service).get(7L, 1L, null);
        mvc.perform(get(ANALYSIS).header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());

        doThrow(new IncidentNotAssignedException()).when(service).get(7L, 1L, null);
        mvc.perform(get(ANALYSIS).header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());

        doThrow(new AnalysisVersionNotFoundException(99)).when(service).get(7L, 1L, 99L);
        mvc.perform(get(ANALYSIS).param("versionId", "99").header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());
    }

    @Test
    void 재시도는_202와_QUEUED_작업을_돌려주고_직원_id를_넘긴다() throws Exception {
        when(service.retry(7L, 20L)).thenReturn(new AiJobResponse(20, JobType.TIMELINE, JobStatus.QUEUED));

        mvc.perform(post(RETRY).header("Authorization", EMPLOYEE))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(20))
                .andExpect(jsonPath("$.jobType").value("TIMELINE"))
                .andExpect(jsonPath("$.jobStatus").value("QUEUED"));
        verify(service).retry(7L, 20L);
    }

    @Test
    void 재시도_오류는_404_403_409로_응답한다() throws Exception {
        doThrow(new AiJobNotFoundException(20)).when(service).retry(anyLong(), anyLong());
        mvc.perform(post(RETRY).header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());

        doThrow(new IncidentNotAssignedException()).when(service).retry(anyLong(), anyLong());
        mvc.perform(post(RETRY).header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());

        doThrow(new AiJobNotRetryableException("FAILED가 아님")).when(service).retry(anyLong(), anyLong());
        mvc.perform(post(RETRY).header("Authorization", EMPLOYEE)).andExpect(status().isConflict());
    }
}
