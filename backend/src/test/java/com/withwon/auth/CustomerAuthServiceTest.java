package com.withwon.auth;

import com.withwon.domain.customer.Customer;
import com.withwon.domain.customer.CustomerRepository;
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
class CustomerAuthServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AuthSessionRepository authSessionRepository;

    @Mock
    private LoginAttemptGuard loginAttemptGuard;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private Customer customer;

    @Test
    void savesSessionAndReturnsTokenWhenCredentialsAreValid() {
        CustomerAuthService service = new CustomerAuthService(
                customerRepository,
                authSessionRepository,
                loginAttemptGuard,
                jwtTokenService,
                Clock.fixed(Instant.parse("2026-11-25T00:00:00Z"), ZoneOffset.UTC));

        when(customer.getId()).thenReturn(7L);
        when(loginAttemptGuard.<Customer>verify(eq("CUSTOMER"), eq("customer01"), eq("password"), any(), any()))
                .thenReturn(customer);
        when(jwtTokenService.issue(7L, "CUSTOMER")).thenReturn("jwt-token");
        when(jwtTokenService.getExpirationSeconds()).thenReturn(3600L);

        CustomerLoginResponse response = service.login(
                new CustomerLoginRequest("customer01", "password"));

        assertThat(response.accessToken()).isEqualTo("jwt-token");
        assertThat(response.userId()).isEqualTo(7L);
        assertThat(response.role()).isEqualTo("CUSTOMER");

        ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
        verify(authSessionRepository).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getTokenHash()).isNotEqualTo("jwt-token");
        assertThat(sessionCaptor.getValue().getExpiresAt())
                .isEqualTo(java.time.LocalDateTime.of(2026, 11, 25, 1, 0));
    }

    @Test
    void rejectsInvalidPasswordWithoutCreatingSession() {
        CustomerAuthService service = new CustomerAuthService(
                customerRepository,
                authSessionRepository,
                loginAttemptGuard,
                jwtTokenService,
                Clock.systemUTC());

        when(loginAttemptGuard.<Customer>verify(eq("CUSTOMER"), eq("customer01"), eq("wrong"), any(), any()))
                .thenThrow(new InvalidCredentialsException());

        assertThatThrownBy(() -> service.login(
                new CustomerLoginRequest("customer01", "wrong")))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(authSessionRepository, never()).save(any(AuthSession.class));
    }
}
