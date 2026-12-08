package com.withwon.employee.analysis.controller;

import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.ai.AiJobNotFoundException;
import com.withwon.domain.ai.AiJobNotRetryableException;
import com.withwon.domain.ai.AiJobRequestInvalidException;
import com.withwon.domain.ai.AnalysisScope;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.ai.EvidenceStillReadingException;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Job;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Event;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Summary;
import com.withwon.employee.analysis.controller.IncidentAnalysisResponse.Version;
import com.withwon.employee.analysis.service.EmployeeAnalysisService;
import com.withwon.integration.ai.dto.AiJobRequest;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 시큐리티 설정까지 붙여(AuthConfig는 AuthErrorResponseWriter가 쓰는 ObjectMapper 때문에 필요) @PreAuthorize와 상태 코드, 응답 JSON 구조를 확인한다(서비스와 토큰 확인만 mock). */
@WebMvcTest(EmployeeAnalysisController.class)
@Import({EmployeeAnalysisControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class})
class EmployeeAnalysisControllerTest {

    private static final String ANALYSIS = "/api/v1/employee/incidents/1/analysis";
    private static final String RETRY = "/api/v1/employee/jobs/20/retry";
    private static final String CREATE_JOB = "/api/v1/employee/incidents/1/jobs";
    private static final String JOB = "/api/v1/employee/jobs/30";
    private static final String EMPLOYEE = "Bearer employee-token";
    private static final String CUSTOMER = "Bearer customer-token";
    private static final String BODY = """
            {"jobType": "TIMELINE", "scope": "EVIDENCE", "evidenceVersionIds": [3, 4],
             "instruction": "이체 시각을 다시 확인해 주세요", "baseAnalysisVersionId": 5, "version": 2}""";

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
    void 토큰이_없으면_모든_API가_401() throws Exception {
        mvc.perform(get(ANALYSIS)).andExpect(status().isUnauthorized());
        mvc.perform(post(RETRY)).andExpect(status().isUnauthorized());
        mvc.perform(post(CREATE_JOB)).andExpect(status().isUnauthorized());
        mvc.perform(get(JOB)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void 고객_토큰이면_모든_API가_403() throws Exception {
        mvc.perform(get(ANALYSIS).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        mvc.perform(post(RETRY).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        mvc.perform(post(CREATE_JOB).header("Authorization", CUSTOMER).header("Idempotency-Key", "k-1")
                .contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        mvc.perform(get(JOB).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void 조회는_직원_id를_서비스에_넘기고_명세_필드대로_JSON_본문을_준다() throws Exception {
        LocalDateTime at = LocalDateTime.of(2026, 11, 30, 10, 0);
        var timelineJob = new Job(20, JobType.TIMELINE, null, JobStatus.FAILED, "LLM_FORMAT",
                "다시 요청해도 AI 응답 형식이 올바르지 않습니다.", 0, at);
        var readJob = new Job(7, JobType.READ, 3L, JobStatus.FAILED, "READ_ERROR", "텍스트 추출 중 오류가 발생했습니다.", 3, at);
        var original = new IncidentAnalysisResponse.AiOriginal(at, "MINUTE", "AI가 쓴 설명", "{\"what\":\"원본\"}");
        var event = new Event(1, 5L, at, "MINUTE", "이체함", false, "{\"quotes\":[{\"seq\":3}]}", "EMPLOYEE", 4L, "시각 정정", original);
        var change = new IncidentAnalysisResponse.Change(8, JobType.TIMELINE, 14, 5L, at);
        var discrepancy = new IncidentAnalysisResponse.Discrepancy("6-0", "송금액 불일치", "VERIFIED", "[{\"seq\":1}]", "RESOLVED",
                "1,000,000원", "통장 확인", 7L, at);
        when(service.get(7L, 1L, null)).thenReturn(new IncidentAnalysisResponse(
                List.of(timelineJob, readJob),
                List.of(new Version(6, 7, 13, JobType.SUMMARY, at, false, "APPROVED"), new Version(5, 6, 12, JobType.TIMELINE, at, true, "PENDING")),
                new Summary(6, "{\"type\":\"SUMMARY\"}"), List.of(discrepancy), List.of(change),
                List.of(), List.of(event), "VERIFIED",
                new IncidentAnalysisResponse.FraudClassification("AGENCY_IMPERSONATION", "기관 사칭", "검찰 수사관을 사칭했다",
                        "{\"status\":\"VERIFIED\",\"evidence\":[{\"seq\":2}]}",
                        List.of(new IncidentAnalysisResponse.Method("MALICIOUS_APP", "악성 앱")), true)));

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
                .andExpect(jsonPath("$.events[0].evidenceData.quotes[0].seq").value(3))
                .andExpect(jsonPath("$.versions[0].reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$.events[0].sourceType").value("EMPLOYEE"))
                .andExpect(jsonPath("$.events[0].previousEventId").value(4))
                .andExpect(jsonPath("$.events[0].editReason").value("시각 정정"))
                .andExpect(jsonPath("$.events[0].aiOriginal.description").value("AI가 쓴 설명"))
                .andExpect(jsonPath("$.events[0].aiOriginal.evidenceData.what").value("원본"))
                .andExpect(jsonPath("$.changes[0].changeId").value(8))
                .andExpect(jsonPath("$.changes[0].beforeAnalysisVersionId").value(5))
                .andExpect(jsonPath("$.discrepancies[0].discrepancyId").value("6-0"))
                .andExpect(jsonPath("$.discrepancies[0].aiEvidence[0].seq").value(1))
                .andExpect(jsonPath("$.discrepancies[0].confirmedValue").value("1,000,000원"))
                .andExpect(jsonPath("$.fraudType.value").value("AGENCY_IMPERSONATION"))
                .andExpect(jsonPath("$.fraudType.label").value("기관 사칭"))
                .andExpect(jsonPath("$.fraudType.reason").value("검찰 수사관을 사칭했다"))
                .andExpect(jsonPath("$.fraudType.finding.status").value("VERIFIED"))
                .andExpect(jsonPath("$.fraudType.finding.evidence[0].seq").value(2))
                .andExpect(jsonPath("$.fraudType.methods[0].code").value("MALICIOUS_APP"))
                .andExpect(jsonPath("$.fraudType.methods[0].label").value("악성 앱"))
                .andExpect(jsonPath("$.fraudType.outdated").value(true));
        verify(service).get(7L, 1L, null);
    }

    @Test
    void 요약이_없으면_summary는_null이고_events는_빈_배열이다() throws Exception {
        when(service.get(7L, 1L, null)).thenReturn(new IncidentAnalysisResponse(List.of(), List.of(), null, List.of(), List.of(),
                List.of(), List.of(), null, null));

        mvc.perform(get(ANALYSIS).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value((Object) null))
                .andExpect(jsonPath("$.fraudType").value((Object) null))
                .andExpect(jsonPath("$.events.length()").value(0));
    }

    @Test
    void versionId_쿼리를_서비스에_넘긴다() throws Exception {
        when(service.get(7L, 1L, 5L)).thenReturn(new IncidentAnalysisResponse(List.of(), List.of(), null, List.of(), List.of(),
                List.of(), List.of(), null, null));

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

    @Test
    void 재분석_요청은_202와_작업을_돌려주고_직원_사건_본문_키를_서비스에_넘긴다() throws Exception {
        var request = new AiJobRequest(JobType.TIMELINE, AnalysisScope.EVIDENCE, List.of(3L, 4L), "이체 시각을 다시 확인해 주세요", 5L, 2L);
        when(service.createJob(7L, 1L, "k-1", request)).thenReturn(new AiJobResponse(30, JobType.TIMELINE, JobStatus.QUEUED));

        mvc.perform(post(CREATE_JOB).header("Authorization", EMPLOYEE).header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(30))
                .andExpect(jsonPath("$.jobType").value("TIMELINE"))
                .andExpect(jsonPath("$.jobStatus").value("QUEUED"));
        verify(service).createJob(7L, 1L, "k-1", request);
    }

    @Test
    void 재분석_요청에_Idempotency_Key_헤더가_없으면_400() throws Exception {
        mvc.perform(post(CREATE_JOB).header("Authorization", EMPLOYEE).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void 재분석_요청에_jobType이나_version이_없거나_요청문이_1000자를_넘으면_400() throws Exception {
        for (String body : List.of("{\"version\": 2}", "{\"jobType\": \"TIMELINE\"}",
                "{\"jobType\": \"TIMELINE\", \"version\": 2, \"instruction\": \"" + "가".repeat(1001) + "\"}")) {
            mvc.perform(post(CREATE_JOB).header("Authorization", EMPLOYEE).header("Idempotency-Key", "k-1")
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void 재분석_요청_오류는_403_404_409_400으로_응답한다() throws Exception {
        var post = post(CREATE_JOB).header("Authorization", EMPLOYEE).header("Idempotency-Key", "k-1")
                .contentType(MediaType.APPLICATION_JSON).content(BODY);

        doThrow(new IncidentNotAssignedException()).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isForbidden());

        doThrow(new AnalysisVersionNotFoundException(5)).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isNotFound());

        doThrow(new IncidentVersionConflictException()).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isConflict());

        doThrow(new IdempotencyConflictException()).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isConflict());

        doThrow(new EvidenceStillReadingException()).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isConflict());

        doThrow(new AiJobRequestInvalidException("서류를 고르지 못함")).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isBadRequest());
    }

    @Test
    void 재분석_요청이_거절되면_본문에_담당자용_문구를_준다() throws Exception {
        var post = post(CREATE_JOB).header("Authorization", EMPLOYEE).header("Idempotency-Key", "k-1")
                .contentType(MediaType.APPLICATION_JSON).content(BODY);

        doThrow(new AiJobRequestInvalidException("신분증은 분석에 넣지 않습니다.")).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_JOB_REQUEST_INVALID"))
                .andExpect(jsonPath("$.message").value("신분증은 분석에 넣지 않습니다."));

        doThrow(new EvidenceStillReadingException()).when(service).createJob(anyLong(), anyLong(), anyString(), any());
        mvc.perform(post).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVIDENCE_STILL_READING"))
                .andExpect(jsonPath("$.message").value("텍스트를 읽고 있는 서류가 있습니다. 서류 읽기가 끝난 뒤 다시 요청하세요."));
    }

    @Test
    void 작업_상태_조회는_완료되면_결과_버전을_준다() throws Exception {
        when(service.getJob(7L, 30L)).thenReturn(new AiJobStatusResponse(30, JobType.TIMELINE, JobStatus.DONE,
                new AiJobStatusResponse.Result(6), null));

        mvc.perform(get(JOB).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(30))
                .andExpect(jsonPath("$.jobType").value("TIMELINE"))
                .andExpect(jsonPath("$.jobStatus").value("DONE"))
                .andExpect(jsonPath("$.result.analysisVersionId").value(6))
                .andExpect(jsonPath("$.failureReason").value((Object) null));
        verify(service).getJob(7L, 30L);
    }

    @Test
    void 실패한_작업도_200에_failureReason을_준다() throws Exception {
        when(service.getJob(7L, 30L)).thenReturn(new AiJobStatusResponse(30, JobType.SUMMARY, JobStatus.FAILED, null,
                "AI가 응답을 거절했습니다."));

        mvc.perform(get(JOB).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobStatus").value("FAILED"))
                .andExpect(jsonPath("$.result").value((Object) null))
                .andExpect(jsonPath("$.failureReason").value("AI가 응답을 거절했습니다."));
    }

    @Test
    void 작업_상태_조회_오류는_404_403으로_응답한다() throws Exception {
        doThrow(new AiJobNotFoundException(30)).when(service).getJob(7L, 30L);
        mvc.perform(get(JOB).header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());

        doThrow(new IncidentNotAssignedException()).when(service).getJob(7L, 30L);
        mvc.perform(get(JOB).header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());
    }
}
