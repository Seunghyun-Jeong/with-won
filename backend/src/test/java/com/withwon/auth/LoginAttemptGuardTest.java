package com.withwon.auth;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginAttemptGuardTest {

    @Test
    void comparesMissingAccountAgainstDummyHashAndRejectsEvenIfItMatches() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        ResultSet row = mock(ResultSet.class);
        LocalDateTime now = LocalDateTime.of(2026, 12, 7, 0, 0);
        when(row.getObject("expires_at", LocalDateTime.class)).thenReturn(now);
        when(row.getObject("checked_at", LocalDateTime.class)).thenReturn(now);
        when(jdbc.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                eq("CUSTOMER"), eq("missing-user"))).thenAnswer(call -> {
            RowMapper<?> mapper = call.getArgument(1);
            return mapper.mapRow(row, 0);
        });
        when(encoder.encode(any())).thenReturn("dummy-hash");
        when(encoder.matches("password", "dummy-hash")).thenReturn(true);
        LoginAttemptGuard guard = new LoginAttemptGuard(jdbc, encoder);

        assertThatThrownBy(() -> guard.verify("CUSTOMER", "missing-user", "password", Optional::empty, Function.identity()))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(encoder).matches("password", "dummy-hash");
    }
}
