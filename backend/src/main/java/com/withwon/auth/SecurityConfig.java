package com.withwon.auth;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /** 쿠버네티스 probe 경로. JwtAuthenticationFilter도 이 경로는 토큰을 보지 않아 같은 값을 쓴다. */
    static final String HEALTH_PATH = "/actuator/health";

    /** 로그인 경로. permitAll이지만 JwtAuthenticationFilter는 authorizeHttpRequests와 무관하게 모든 요청의 토큰을 검사하므로,
     * 브라우저에 남은 만료/무효 토큰이 섞여 들어오면 로그인 자체가 401로 막힌다. 이 상수를 필터와 공유해 같은 경로를 건너뛴다. */
    static final List<String> AUTH_LOGIN_PATHS = List.of(
            "/api/v1/auth/customer/login",
            "/api/v1/auth/employee/login");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            JwtAuthenticationFilter jwtAuthenticationFilter,
                                            JwtAuthenticationEntryPoint authenticationEntryPoint,
                                            JwtAccessDeniedHandler accessDeniedHandler) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        // 컨트롤러에서 처리 안 된 예외(S3 오류, 파일 없음 등)는 Tomcat이 /error로 다시 디스패치한다.
                        // JwtAuthenticationFilter는 OncePerRequestFilter라 이 디스패치에서 다시 돌지 않아 익명으로 보이므로,
                        // 막아 두면 원래 500/404가 401로 바뀌고 프론트는 로그인 만료로 처리해 사용자를 로그아웃시킨다.
                        // 경로(/error)가 아니라 디스패치 종류로 열어서, 외부에서 /error를 직접 부르는 요청은 계속 인증을 거친다.
                        // SseEmitter가 끝나거나 타임아웃되면 컨테이너가 ASYNC로 다시 디스패치한다. 이 디스패치도 JwtAuthenticationFilter를 다시 타지 않아
                        // 인증이 비어 401이 되므로 연다. 원래 요청에서 이미 인증과 권한 검사를 마쳤다.
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()
                        .requestMatchers(
                                AUTH_LOGIN_PATHS.toArray(String[]::new))
                        .permitAll()
                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml",
                                HEALTH_PATH + "/**"
                        ).permitAll()
                        .anyRequest().authenticated())
                .build();
    }
}
