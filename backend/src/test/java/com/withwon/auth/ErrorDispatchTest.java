package com.withwon.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 컨트롤러에서 처리 안 된 예외가 /error 재디스패치에서 401로 바뀌지 않는지 실제 Tomcat으로 본다.
 * 401이 나가면 프론트가 로그인 만료로 처리해 로그아웃시키므로(S3 파일 저장·조회 실패 때 "로그인 튕김"으로 보였다),
 * 원래 상태 코드가 그대로 나가야 한다. MockMvc는 이 재디스패치를 흉내 내지 못한다.
 */
@SpringBootTest(classes = ErrorDispatchTest.App.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class ErrorDispatchTest {

    @Configuration
    @ImportAutoConfiguration({
            PropertyPlaceholderAutoConfiguration.class, TomcatServletWebServerAutoConfiguration.class,
            DispatcherServletAutoConfiguration.class, WebMvcAutoConfiguration.class, ErrorMvcAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class,
            SecurityAutoConfiguration.class, ServletWebSecurityAutoConfiguration.class,
            SecurityFilterAutoConfiguration.class})
    @Import({AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class,
            JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class, App.FailingController.class})
    static class App {

        // 저장소 예외(S3 오류, 파일 없음)를 대신해 처리 안 된 예외를 던진다.
        @RestController
        static class FailingController {
            @GetMapping("/api/v1/test/failure")
            String failure() {
                throw new IllegalStateException("Could not store evidence file.");
            }
        }
    }

    private static final String GOOD_TOKEN = "Bearer valid-token";
    private static final String BAD_TOKEN = "Bearer invalid-token";

    @Value("${local.server.port}")
    private int port;
    @MockitoBean
    private AuthSessionService sessions;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void 준비() {
        when(sessions.authenticate(anyString())).thenThrow(new InvalidTokenException());
        doReturn(new AuthSessionService.SessionPrincipal(1L, "CUSTOMER")).when(sessions).authenticate("valid-token");
    }

    private HttpResponse<String> get(String path, String authorization) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void 로그인한_요청에서_처리_안_된_예외가_나면_401이_아니라_500이다() throws Exception {
        assertThat(get("/api/v1/test/failure", GOOD_TOKEN).statusCode()).isEqualTo(500);
    }

    @Test
    void 로그인한_요청이_없는_경로면_401이_아니라_404다() throws Exception {
        assertThat(get("/api/v1/test/missing", GOOD_TOKEN).statusCode()).isEqualTo(404);
    }

    @Test
    void 오류_응답에_예외_메시지와_스택이_나가지_않는다() throws Exception {
        assertThat(get("/api/v1/test/failure", GOOD_TOKEN).body())
                .doesNotContain("Could not store evidence file", "IllegalStateException", "at com.withwon");
    }

    @Test
    void 토큰_없는_요청은_여전히_401이다() throws Exception {
        assertThat(get("/api/v1/test/failure", null).statusCode()).isEqualTo(401);
        assertThat(get("/api/v1/test/missing", null).statusCode()).isEqualTo(401);
    }

    @Test
    void 잘못된_토큰은_여전히_401이다() throws Exception {
        assertThat(get("/api/v1/test/failure", BAD_TOKEN).statusCode()).isEqualTo(401);
    }

    @Test
    void error_경로를_직접_부르면_인증을_거친다() throws Exception {
        assertThat(get("/error", null).statusCode()).isEqualTo(401);
    }
}
