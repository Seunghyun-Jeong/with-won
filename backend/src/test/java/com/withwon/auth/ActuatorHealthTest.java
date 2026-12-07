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
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.endpoint.EndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.endpoint.web.WebEndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.env.EnvironmentEndpointAutoConfiguration;
import org.springframework.boot.actuate.endpoint.web.WebEndpointsSupplier;
import org.springframework.boot.actuate.autoconfigure.info.InfoEndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementContextAutoConfiguration;
import org.springframework.boot.autoconfigure.availability.ApplicationAvailabilityAutoConfiguration;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.AvailabilityProbesAutoConfiguration;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.HealthEndpointAutoConfiguration;
import org.springframework.boot.health.autoconfigure.application.AvailabilityHealthContributorAutoConfiguration;
import org.springframework.boot.health.autoconfigure.contributor.HealthContributorAutoConfiguration;
import org.springframework.boot.health.autoconfigure.registry.HealthContributorRegistryAutoConfiguration;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.servlet.autoconfigure.actuate.web.ServletManagementContextAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.actuate.endpoint.web.WebMvcHealthEndpointExtensionAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 실제 Tomcat을 띄워 health 엔드포인트를 본다. MockMvc는 처리 안 된 오류가 인증이 필요한 /error로 넘어가는 것을
 * 흉내 내지 못해서, readiness DOWN(503)이 401로 바뀌지 않는지는 이렇게만 증명된다. MySQL 없이 돌도록 필요한 자동 설정만 올리고
 * DB 대신 가짜 db HealthIndicator를 쓴다. JwtAuthenticationFilter는 운영과 같이 시큐리티 체인 밖에도 등록된 채로 둔다.
 */
@SpringBootTest(classes = ActuatorHealthTest.App.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class ActuatorHealthTest {

    @Configuration
    @ImportAutoConfiguration({
            PropertyPlaceholderAutoConfiguration.class, TomcatServletWebServerAutoConfiguration.class,
            DispatcherServletAutoConfiguration.class, WebMvcAutoConfiguration.class, ErrorMvcAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class,
            SecurityAutoConfiguration.class, ServletWebSecurityAutoConfiguration.class,
            SecurityFilterAutoConfiguration.class, ManagementWebSecurityAutoConfiguration.class,
            ApplicationAvailabilityAutoConfiguration.class, ManagementContextAutoConfiguration.class,
            ServletManagementContextAutoConfiguration.class, EndpointAutoConfiguration.class,
            WebEndpointAutoConfiguration.class, HealthContributorRegistryAutoConfiguration.class,
            HealthContributorAutoConfiguration.class, AvailabilityHealthContributorAutoConfiguration.class,
            HealthEndpointAutoConfiguration.class, AvailabilityProbesAutoConfiguration.class,
            WebMvcHealthEndpointExtensionAutoConfiguration.class,
            EnvironmentEndpointAutoConfiguration.class, InfoEndpointAutoConfiguration.class})
    @Import({AuthConfig.class, SecurityConfig.class, JwtAuthenticationFilter.class, JwtAuthenticationEntryPoint.class,
            JwtAccessDeniedHandler.class, AuthErrorResponseWriter.class})
    static class App {
        static final AtomicBoolean DB_UP = new AtomicBoolean(true);

        // 빈 이름이 dbHealthIndicator라 health 이름은 db가 되어 readiness 그룹의 db에 걸린다.
        @Bean
        AbstractHealthIndicator dbHealthIndicator() {
            return new AbstractHealthIndicator() {
                @Override
                protected void doHealthCheck(Health.Builder builder) {
                    if (DB_UP.get()) {
                        builder.up();
                    } else {
                        builder.down();
                    }
                }
            };
        }
    }

    private static final String BAD_TOKEN = "Bearer invalid-token";
    private static final String GOOD_TOKEN = "Bearer valid-token";

    @Value("${local.server.port}")
    private int port;
    @MockitoBean
    private AuthSessionService sessions;
    @Autowired
    private WebEndpointsSupplier webEndpoints;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void 준비() {
        App.DB_UP.set(true);
        when(sessions.authenticate(anyString())).thenThrow(new InvalidTokenException());
        doReturn(new AuthSessionService.SessionPrincipal(1L, "EMPLOYEE")).when(sessions).authenticate("valid-token");
    }

    private HttpResponse<String> get(String path, String authorization) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void DB가_살아_있으면_readiness와_liveness는_200이고_status는_UP이다() throws Exception {
        HttpResponse<String> readiness = get("/actuator/health/readiness", null);
        HttpResponse<String> liveness = get("/actuator/health/liveness", null);

        assertThat(readiness.statusCode()).isEqualTo(200);
        assertThat(readiness.body()).contains("\"status\":\"UP\"");
        assertThat(liveness.statusCode()).isEqualTo(200);
        assertThat(liveness.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void DB가_끊기면_readiness는_401이_아니라_503이고_liveness는_그대로_200이다() throws Exception {
        App.DB_UP.set(false);

        HttpResponse<String> readiness = get("/actuator/health/readiness", null);
        HttpResponse<String> liveness = get("/actuator/health/liveness", null);

        assertThat(readiness.statusCode()).isEqualTo(503);
        assertThat(readiness.body()).contains("\"status\":\"DOWN\"");
        assertThat(liveness.statusCode()).isEqualTo(200);
    }

    @Test
    void 토큰_없이도_health_세_경로에_접근할_수_있다() throws Exception {
        assertThat(get("/actuator/health", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/health/liveness", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/health/readiness", null).statusCode()).isEqualTo(200);
    }

    @Test
    void 잘못된_토큰이_붙어도_liveness와_readiness는_401이_아니다() throws Exception {
        assertThat(get("/actuator/health/liveness", BAD_TOKEN).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/health/readiness", BAD_TOKEN).statusCode()).isEqualTo(200);

        App.DB_UP.set(false);
        assertThat(get("/actuator/health/readiness", BAD_TOKEN).statusCode()).isEqualTo(503);
    }

    @Test
    void web으로_노출된_엔드포인트는_health뿐이다() {
        // 노출 여부는 상태 코드가 아니라 노출 목록으로 확인하고, 아래 요청으로 내용이 안 나가는 것도 본다.
        // (/error 재디스패치가 401로 바뀌던 문제는 SecurityConfig에서 고쳤고 ErrorDispatchTest가 본다.)
        assertThat(webEndpoints.getEndpoints()).extracting(endpoint -> endpoint.getEndpointId().toLowerCaseString())
                .containsExactly("health");
    }

    @Test
    void health_외_엔드포인트_요청은_200이_아니고_내용이_나가지_않는다() throws Exception {
        for (String path : new String[] {"/actuator/env", "/actuator/beans", "/actuator/info", "/actuator/metrics"}) {
            HttpResponse<String> response = get(path, GOOD_TOKEN);
            assertThat(response.statusCode()).as(path).isNotEqualTo(200);
            assertThat(response.body()).as(path).doesNotContain("propertySources", "contexts");
        }
    }

    @Test
    void health_상세는_기본값대로_내려가지_않는다() throws Exception {
        assertThat(get("/actuator/health", null).body()).doesNotContain("components", "db");
    }

    @Test
    void healthx_같은_경로는_잘못된_토큰이면_여전히_401이다() throws Exception {
        assertThat(get("/actuator/healthx", BAD_TOKEN).statusCode()).isEqualTo(401);
        assertThat(get("/actuator/healthx/liveness", BAD_TOKEN).statusCode()).isEqualTo(401);
    }
}
