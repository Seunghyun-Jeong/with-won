package com.withwon.employee.review.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.review.ReviewType;
import com.withwon.domain.timeline.TimePrecision;
import com.withwon.employee.review.service.ApplicationConfirmService;
import com.withwon.employee.review.service.EmployeeReviewService;
import com.withwon.employee.review.service.NoteService;
import com.withwon.employee.review.service.ReviewDataService;
import com.withwon.integration.ai.dto.EvidenceReference;
import java.time.LocalDateTime;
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

/** 시큐리티 설정까지 붙여 권한, 요청 본문 변환(reviewType별 payload), 상태 코드를 확인한다(서비스와 토큰 확인만 mock). */
@WebMvcTest(EmployeeReviewController.class)
@Import({EmployeeReviewControllerTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class})
class EmployeeReviewControllerTest {

    private static final String URL = "/api/v1/employee/incidents/1/review-actions";
    private static final String EMPLOYEE = "Bearer employee-token";
    private static final String CUSTOMER = "Bearer customer-token";

    /** EmployeeAnalysisControllerTest와 같은 이유로 인증 필터를 시큐리티 체인 안에서만 돌린다. */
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
    private EmployeeReviewService service;
    @MockitoBean
    private ReviewDataService data;
    @MockitoBean
    private NoteService noteService;
    @MockitoBean
    private ApplicationConfirmService confirmService;

    @BeforeEach
    void tokens() {
        when(sessions.authenticate("employee-token")).thenReturn(new SessionPrincipal(7L, "EMPLOYEE"));
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(8L, "CUSTOMER"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request(String body) {
        return post(URL).header("Authorization", EMPLOYEE).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void 토큰이_없으면_401이고_고객_토큰이면_403이다() throws Exception {
        String body = "{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"payload\":{\"changeId\":2},\"version\":3}";

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).header("Authorization", CUSTOMER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void AI_CHANGE_요청은_changeId_payload로_변환되고_응답은_200이다() throws Exception {
        var expected = new ReviewActionRequest(ReviewType.AI_CHANGE, "APPROVE", new AiChangePayload(2L), "확인함", 3L);
        when(service.save(7L, 1L, expected)).thenReturn(new ReviewActionResponse(ReviewType.AI_CHANGE, "2", "APPROVED", 4L));

        mvc.perform(request("{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"payload\":{\"changeId\":2},\"reason\":\"확인함\",\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewType").value("AI_CHANGE"))
                .andExpect(jsonPath("$.targetId").value("2"))
                .andExpect(jsonPath("$.reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$.version").value(4));
        verify(service).save(7L, 1L, expected);
    }

    @Test
    void reviewType에_따라_payload가_종류별_record로_변환된다() throws Exception {
        when(service.save(eq(7L), eq(1L), any())).thenReturn(new ReviewActionResponse(ReviewType.TIMELINE, "9", "CONFIRMED", 4L));

        var timeline = new ReviewActionRequest(ReviewType.TIMELINE, "UPDATE", new TimelinePayload(5L,
                new TimelinePayload.EventInput(LocalDateTime.of(2026, 11, 18, 14, 30), TimePrecision.MINUTE, "이체함",
                        List.of(new EvidenceReference(11L, 2)))), "시각 정정", 3L);
        mvc.perform(request("""
                {"reviewType":"TIMELINE","action":"UPDATE","reason":"시각 정정","version":3,
                 "payload":{"eventId":5,"event":{"occurredAt":"2026-11-18T14:30:00","timePrecision":"MINUTE","description":"이체함",
                  "evidence":[{"evidenceVersionId":11,"chunkId":2}]}}}""")).andExpect(status().isOk());
        verify(service).save(7L, 1L, timeline);

        var classification = new ReviewActionRequest(ReviewType.CLASSIFICATION, "UPDATE", new ClassificationPayload(5L, "ID_CARD"), "사유", 3L);
        mvc.perform(request("""
                {"reviewType":"CLASSIFICATION","action":"UPDATE","reason":"사유","version":3,
                 "payload":{"evidenceFileId":5,"documentType":"ID_CARD"}}""")).andExpect(status().isOk());
        verify(service).save(7L, 1L, classification);

        var discrepancy = new ReviewActionRequest(ReviewType.DISCREPANCY, "RESOLVE", new DiscrepancyPayload("3-0", "1,000,000원",
                List.of(new EvidenceReference(11L, 2))), "사유", 3L);
        mvc.perform(request("""
                {"reviewType":"DISCREPANCY","action":"RESOLVE","reason":"사유","version":3,
                 "payload":{"discrepancyId":"3-0","confirmedValue":"1,000,000원","evidenceReferences":[{"evidenceVersionId":11,"chunkId":2}]}}"""))
                .andExpect(status().isOk());
        verify(service).save(7L, 1L, discrepancy);
    }

    @Test
    void 필수_값이_없거나_알_수_없는_reviewType이면_400이다() throws Exception {
        for (String body : List.of(
                "{\"action\":\"APPROVE\",\"payload\":{\"changeId\":2},\"version\":3}",
                "{\"reviewType\":\"AI_CHANGE\",\"payload\":{\"changeId\":2},\"version\":3}",
                "{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"version\":3}",
                "{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"payload\":{\"changeId\":2}}",
                "{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"payload\":{},\"version\":3}",
                "{\"reviewType\":\"OTHER\",\"action\":\"APPROVE\",\"payload\":{\"changeId\":2},\"version\":3}",
                "{\"reviewType\":\"CLASSIFICATION\",\"action\":\"UPDATE\",\"payload\":{\"evidenceFileId\":5},\"version\":3}",
                "{\"reviewType\":\"DISCREPANCY\",\"action\":\"RESOLVE\",\"payload\":{\"discrepancyId\":\"3-0\",\"evidenceReferences\":[{\"evidenceVersionId\":11}]},\"version\":3}")) {
            mvc.perform(request(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void 서비스_오류는_404_403_409_400으로_응답한다() throws Exception {
        String body = "{\"reviewType\":\"AI_CHANGE\",\"action\":\"APPROVE\",\"payload\":{\"changeId\":2},\"version\":3}";

        doThrow(new IncidentNotFoundException()).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isNotFound());
        doThrow(new IncidentNotAssignedException()).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isForbidden());
        doThrow(new ReviewTargetNotFoundException("대상이 없음")).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isNotFound());
        doThrow(new IncidentVersionConflictException()).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isConflict());
        doThrow(new ReviewStateConflictException("대기 중이 아님")).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isConflict());
        doThrow(new ReviewRequestInvalidException("action이 틀림")).when(service).save(eq(7L), eq(1L), any());
        mvc.perform(request(body)).andExpect(status().isBadRequest());
    }

    private static final String DATA_URL = "/api/v1/employee/incidents/1/review-data";

    @Test
    void 검수_자료_조회는_토큰이_없으면_401이고_고객_토큰이면_403이다() throws Exception {
        mvc.perform(get(DATA_URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(DATA_URL).header("Authorization", CUSTOMER)).andExpect(status().isForbidden());
        verifyNoInteractions(data);
    }

    @Test
    void 검수_자료_조회는_section을_안_주면_EVIDENCE이고_서류와_분류_결과를_준다() throws Exception {
        String evidence = "[{\"evidenceVersionId\":11,\"seq\":1,\"quote\":\"사건사고사실확인원\",\"verified\":true}]";
        when(data.get(7L, 1L, "EVIDENCE")).thenReturn(new ReviewDataResponse(
                List.of(new ReviewDataResponse.EvidenceFileItem(5, "EVIDENCE", "CUSTOMER", 11, "n.pdf", "application/pdf", null)),
                List.of(new ReviewDataResponse.Classification(5, 11, 21, "INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", evidence, false)),
                List.of(new ReviewDataResponse.DocumentCheckItem(5, 11, 40, true,
                        List.of(new ReviewDataResponse.DocumentIssue("빈 칸이 있다", "VERIFIED", evidence)), true)),
                List.of(), List.of(), null));

        mvc.perform(get(DATA_URL).header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evidenceFiles[0].evidenceFileId").value(5))
                .andExpect(jsonPath("$.evidenceFiles[0].documentType").value("EVIDENCE"))
                .andExpect(jsonPath("$.evidenceFiles[0].classificationSource").value("CUSTOMER"))
                .andExpect(jsonPath("$.evidenceFiles[0].evidenceVersionId").value(11))
                .andExpect(jsonPath("$.evidenceFiles[0].fileName").value("n.pdf"))
                .andExpect(jsonPath("$.evidenceFiles[0].mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.classifications[0].analysisVersionId").value(21))
                .andExpect(jsonPath("$.classifications[0].suggestedType").value("INCIDENT_CONFIRMATION"))
                .andExpect(jsonPath("$.classifications[0].reason").value("제목이 확인원이다"))
                .andExpect(jsonPath("$.classifications[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.classifications[0].evidence[0].seq").value(1))
                .andExpect(jsonPath("$.classifications[0].decided").value(false))
                .andExpect(jsonPath("$.documentChecks[0].evidenceFileId").value(5))
                .andExpect(jsonPath("$.documentChecks[0].evidenceVersionId").value(11))
                .andExpect(jsonPath("$.documentChecks[0].analysisVersionId").value(40))
                .andExpect(jsonPath("$.documentChecks[0].needsSupplement").value(true))
                .andExpect(jsonPath("$.documentChecks[0].outdated").value(true))
                .andExpect(jsonPath("$.documentChecks[0].issues[0].text").value("빈 칸이 있다"))
                .andExpect(jsonPath("$.documentChecks[0].issues[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.documentChecks[0].issues[0].evidence[0].seq").value(1));
        verify(data).get(7L, 1L, "EVIDENCE");
    }

    @Test
    void 검수_자료_조회는_section이_TRANSACTION이면_거래_후보와_확정_금액을_준다() throws Exception {
        when(data.get(7L, 1L, "TRANSACTION")).thenReturn(new ReviewDataResponse(List.of(), List.of(), List.of(),
                List.of(new ReviewDataResponse.AvailableTransaction(1, new java.math.BigDecimal("1250000"),
                        java.time.LocalDateTime.of(2026, 11, 20, 10, 30), "국민", "123-456", "PENDING", false)),
                List.of(), new java.math.BigDecimal("0")));

        mvc.perform(get(DATA_URL + "?section=TRANSACTION").header("Authorization", EMPLOYEE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableTransactions[0].transactionId").value(1))
                .andExpect(jsonPath("$.availableTransactions[0].amount").value(1250000))
                .andExpect(jsonPath("$.availableTransactions[0].counterpartyAccount").value("123-456"))
                .andExpect(jsonPath("$.availableTransactions[0].reviewStatus").value("PENDING"))
                .andExpect(jsonPath("$.availableTransactions[0].reservedByOtherIncident").value(false))
                .andExpect(jsonPath("$.confirmedDamageAmount").value(0));
    }

    @Test
    void 검수_자료_조회의_오류는_404_403_400으로_응답한다() throws Exception {
        doThrow(new IncidentNotFoundException()).when(data).get(7L, 1L, "EVIDENCE");
        mvc.perform(get(DATA_URL).header("Authorization", EMPLOYEE)).andExpect(status().isNotFound());
        doThrow(new IncidentNotAssignedException()).when(data).get(7L, 1L, "EVIDENCE");
        mvc.perform(get(DATA_URL).header("Authorization", EMPLOYEE)).andExpect(status().isForbidden());
        doThrow(new ReviewRequestInvalidException("지원하지 않는 section")).when(data).get(7L, 1L, "TRANSACTION");
        mvc.perform(get(DATA_URL + "?section=TRANSACTION").header("Authorization", EMPLOYEE))
                .andExpect(status().isBadRequest());
    }
}
