package com.withwon.auth;

import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeAuthServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private AuthSessionRepository authSessionRepository;

    @Mock
    private LoginAttemptGuard loginAttemptGuard;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private Employee employee;

    @Test
    void savesEmployeeSessionWhenCredentialsAreValid() {
        EmployeeAuthService service = new EmployeeAuthService(
                employeeRepository,
                authSessionRepository,
                loginAttemptGuard,
                jwtTokenService,
                Clock.fixed(Instant.parse("2026-11-25T00:00:00Z"), ZoneOffset.UTC));

        when(employee.getId()).thenReturn(11L);
        when(loginAttemptGuard.<Employee>verify(eq("EMPLOYEE"), eq("employee01"), eq("password"), any(), any()))
                .thenReturn(employee);
        when(jwtTokenService.issue(11L, "EMPLOYEE")).thenReturn("employee-jwt-token");
        when(jwtTokenService.getExpirationSeconds()).thenReturn(3600L);

        EmployeeLoginResponse response = service.login(
                new EmployeeLoginRequest("employee01", "password"));

        assertThat(response.accessToken()).isEqualTo("employee-jwt-token");
        assertThat(response.userId()).isEqualTo(11L);
        assertThat(response.role()).isEqualTo("EMPLOYEE");

        ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
        verify(authSessionRepository).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getTokenHash()).isNotEqualTo("employee-jwt-token");
        assertThat(sessionCaptor.getValue().getExpiresAt())
                .isEqualTo(java.time.LocalDateTime.of(2026, 11, 25, 1, 0));
    }

    @Test
    void rejectsInvalidEmployeePasswordWithoutCreatingSession() {
        EmployeeAuthService service = new EmployeeAuthService(
                employeeRepository,
                authSessionRepository,
                loginAttemptGuard,
                jwtTokenService,
                Clock.systemUTC());

        when(loginAttemptGuard.<Employee>verify(eq("EMPLOYEE"), eq("employee01"), eq("wrong"), any(), any()))
                .thenThrow(new InvalidCredentialsException());

        assertThatThrownBy(() -> service.login(
                new EmployeeLoginRequest("employee01", "wrong")))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(authSessionRepository, never()).save(any(AuthSession.class));
    }
}
