package com.withwon.customer.evidence.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import com.withwon.customer.evidence.service.CustomerEvidenceAccessService;
import com.withwon.customer.evidence.service.CustomerEvidenceAccessService.PreviewEvidence;
import com.withwon.customer.evidence.service.CustomerEvidenceUploadService;
import com.withwon.domain.evidence.EvidenceQueryService;
import com.withwon.domain.evidence.MaskedCopyNotReadyException;
import com.withwon.domain.evidence.MaskedCopyNotReadyException.Reason;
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

// 고객 미리보기는 사본만 내려주고, 사본이 없으면 409 본문(code, reason, message)이 실제로 나가는지 확인한다(/error로 새어 401이 되지 않게).
@WebMvcTest(CustomerEvidenceController.class)
@Import({CustomerMaskedContentTest.FilterOnlyInChain.class, AuthConfig.class, SecurityConfig.class,
        JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class,
        AuthErrorResponseWriter.class})
class CustomerMaskedContentTest {

    private static final String MASKED = "/api/v1/customer/incidents/10/evidences/55/masked-content";
    private static final String CUSTOMER = "Bearer customer-token";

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
    private CustomerEvidenceAccessService accessService;
    @MockitoBean
    private CustomerEvidenceUploadService uploadService;
    @MockitoBean
    private EvidenceQueryService queryService;

    @BeforeEach
    void setUp() {
        when(sessions.authenticate("customer-token")).thenReturn(new SessionPrincipal(7L, "CUSTOMER"));
    }

    @Test
    void 사본이_있으면_사본과_MASKED_표시를_내려준다() throws Exception {
        when(accessService.loadPreview(7L, 10L, 55L)).thenReturn(
                new PreviewEvidence(new ByteArrayResource(new byte[3]), "image/png", "masked_id.jpg", 3, true));

        mvc.perform(get(MASKED).param("preview", "true").header("Authorization", CUSTOMER))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Evidence-Copy", "MASKED"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Length", "3"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("masked_id.jpg")));
    }

    @Test
    void 사본_대상이_아닌_형식은_원본과_ORIGINAL_표시를_내려준다() throws Exception {
        when(accessService.loadPreview(7L, 10L, 55L)).thenReturn(
                new PreviewEvidence(new ByteArrayResource(new byte[3]), "audio/mpeg", "call.mp3", 3, false));

        mvc.perform(get(MASKED).header("Authorization", CUSTOMER))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Evidence-Copy", "ORIGINAL"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(content().bytes(new byte[3]));
    }

    @Test
    void 읽는_중이면_409와_READING() throws Exception {
        when(accessService.loadPreview(7L, 10L, 55L)).thenThrow(new MaskedCopyNotReadyException(Reason.READING));

        mvc.perform(get(MASKED).header("Authorization", CUSTOMER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MASKED_COPY_NOT_READY"))
                .andExpect(jsonPath("$.reason").value("READING"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void 사본을_만들지_못했으면_409와_UNAVAILABLE() throws Exception {
        when(accessService.loadPreview(7L, 10L, 55L)).thenThrow(new MaskedCopyNotReadyException(Reason.UNAVAILABLE));

        mvc.perform(get(MASKED).header("Authorization", CUSTOMER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("UNAVAILABLE"));
    }

    @Test
    void 다른_고객의_서류는_404() throws Exception {
        when(accessService.loadPreview(7L, 10L, 55L)).thenThrow(new EvidenceNotFoundException());

        mvc.perform(get(MASKED).header("Authorization", CUSTOMER))
                .andExpect(status().isNotFound());
    }
}
