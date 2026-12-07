package com.withwon.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

@Service
class LoginAttemptGuard {

    private static final int MAX_FAILURES = 5;
    private static final Duration ATTEMPT_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;

    LoginAttemptGuard(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    <T> T verify(String role, String loginId, String password,
                 Supplier<Optional<T>> findAccount, Function<T, String> passwordHash) {
        // The caller's login transaction holds the row lock until verification is recorded.
        // Use the same MySQL collation as the account tables for equivalent login IDs.
        jdbc.update("""
                INSERT INTO auth_login_attempts (role, login_id, failed_attempts, expires_at)
                VALUES (?, ?, 0, UTC_TIMESTAMP(6))
                ON DUPLICATE KEY UPDATE login_id = auth_login_attempts.login_id
                """, role, loginId);
        Attempt attempt = jdbc.queryForObject("""
                SELECT failed_attempts, expires_at, UTC_TIMESTAMP(6) AS checked_at
                FROM auth_login_attempts
                WHERE role = ? AND login_id = ?
                FOR UPDATE
                """, (rs, row) -> new Attempt(rs.getInt("failed_attempts"),
                rs.getObject("expires_at", LocalDateTime.class), rs.getObject("checked_at", LocalDateTime.class)),
                role, loginId);

        int failures = attempt.expiresAt().isAfter(attempt.checkedAt()) ? attempt.failures() : 0;
        if (failures >= MAX_FAILURES) {
            Duration remaining = Duration.between(attempt.checkedAt(), attempt.expiresAt());
            long retryAfter = remaining.toSeconds() + (remaining.getNano() == 0 ? 0 : 1);
            throw new LoginRateLimitException(retryAfter);
        }

        Optional<T> account = findAccount.get();
        boolean passwordMatches = passwordEncoder.matches(password, account.map(passwordHash).orElse(dummyPasswordHash));
        if (passwordMatches && account.isPresent()) {
            jdbc.update("DELETE FROM auth_login_attempts WHERE role = ? AND login_id = ?", role, loginId);
            return account.get();
        }

        int nextFailures = failures + 1;
        boolean locked = nextFailures >= MAX_FAILURES;
        LocalDateTime expiresAt = failures == 0 ? attempt.checkedAt().plus(ATTEMPT_WINDOW) : attempt.expiresAt();
        if (locked) expiresAt = attempt.checkedAt().plus(LOCK_DURATION);
        jdbc.update("""
                UPDATE auth_login_attempts
                SET failed_attempts = ?, expires_at = ?
                WHERE role = ? AND login_id = ?
                """, nextFailures, expiresAt, role, loginId);
        if (locked) throw new LoginRateLimitException(LOCK_DURATION.toSeconds());
        throw new InvalidCredentialsException();
    }

    @Scheduled(initialDelay = 10, fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    void discardExpiredAttempts() {
        jdbc.update("""
                DELETE FROM auth_login_attempts
                WHERE expires_at <= UTC_TIMESTAMP(6)
                ORDER BY expires_at
                LIMIT 5000
                """);
    }

    private record Attempt(int failures, LocalDateTime expiresAt, LocalDateTime checkedAt) {}
}
