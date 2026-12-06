package com.withwon.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final AuthSessionService authSessionService;
    private final AuthErrorResponseWriter responseWriter;

    public JwtAuthenticationFilter(AuthSessionService authSessionService,
                                   AuthErrorResponseWriter responseWriter) {
        this.authSessionService = authSessionService;
        this.responseWriter = responseWriter;
    }

    // 잘못된 토큰이 붙은 probe가 401로 끊기지 않게 health 경로는 건너뛴다. /actuator/healthx 같은 경로는 해당하지 않는다.
    // 로그인 경로도 건너뛴다. permitAll이어도 이 필터는 authorizeHttpRequests와 무관하게 먼저 실행되므로,
    // 브라우저에 남은 만료/무효 토큰이 섞여 들어오면 로그인 요청 자체가 401로 막히는 문제가 있었다.
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.equals(SecurityConfig.HEALTH_PATH) || path.startsWith(SecurityConfig.HEALTH_PATH + "/")) {
            return true;
        }
        return SecurityConfig.AUTH_LOGIN_PATHS.contains(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            try {
                AuthSessionService.SessionPrincipal principal = authSessionService
                        .authenticate(authorization.substring("Bearer ".length()));
                var authentication = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + principal.role())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (InvalidTokenException exception) {
                responseWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                        "INVALID_ACCESS_TOKEN", exception.getMessage());
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
