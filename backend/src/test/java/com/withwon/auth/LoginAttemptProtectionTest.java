package com.withwon.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class LoginAttemptProtectionTest {

    private static final String CORRECT_PASSWORD = "fixture-password";
    private final String loginId = "auth-guard-" + UUID.randomUUID();
    private final String missingId = loginId + "-missing";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwords;
    @Autowired private AuthController controller;
    @Autowired private CustomerAuthService customerAuthService;

    @AfterEach
    void deleteFixtures() {
        jdbc.update("""
                DELETE FROM auth_sessions
                WHERE customer_id IN (SELECT id FROM customers WHERE login_id = ?)
                   OR employee_id IN (SELECT id FROM employees WHERE login_id = ?)
                """, loginId, loginId);
        jdbc.update("DELETE FROM customers WHERE login_id = ?", loginId);
        jdbc.update("DELETE FROM employees WHERE login_id = ?", loginId);
        jdbc.update("DELETE FROM auth_login_attempts WHERE login_id IN (?, ?)", loginId, missingId);
    }

    @Test
    void bothLoginEndpointsLimitKnownAndMissingIdsAndRecoverAfterExpiry() throws Exception {
        String hash = passwords.encode(CORRECT_PASSWORD);
        jdbc.update("""
                INSERT INTO customers (bank_customer_key, login_id, password_hash, name, phone, active)
                VALUES (?, ?, ?, 'Auth test', '01000000000', TRUE)
                """, loginId, loginId, hash);
        jdbc.update("INSERT INTO employees (login_id, password_hash, name, active) VALUES (?, ?, 'Auth test', TRUE)",
                loginId, hash);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        for (String role : List.of("customer", "employee")) {
            for (int count = 0; count < 4; count++) {
                login(mvc, role, loginId, "wrong").andExpect(status().isUnauthorized());
                login(mvc, role, missingId, "wrong").andExpect(status().isUnauthorized());
            }
            for (String id : List.of(loginId, missingId)) {
                login(mvc, role, id, "wrong").andExpect(status().isTooManyRequests())
                        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "900"))
                        .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));
                login(mvc, role, id, CORRECT_PASSWORD).andExpect(status().isTooManyRequests())
                        .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("[1-9][0-9]*")))
                        .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));
            }
            login(mvc, role, loginId.toUpperCase(Locale.ROOT), CORRECT_PASSWORD)
                    .andExpect(status().isTooManyRequests());
            String storedRole = role.toUpperCase(Locale.ROOT);
            jdbc.update("UPDATE auth_login_attempts SET expires_at = UTC_TIMESTAMP(6) WHERE role = ? AND login_id IN (?, ?)",
                    storedRole, loginId, missingId);
            login(mvc, role, loginId, "wrong").andExpect(status().isUnauthorized());
            login(mvc, role, missingId, "wrong").andExpect(status().isUnauthorized());
            login(mvc, role, loginId, CORRECT_PASSWORD).andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty());
            assertThat(failures(storedRole, loginId)).isZero();
            assertThat(failures(storedRole, missingId)).isEqualTo(1);
        }
    }

    @Test
    void concurrentAttemptsShareTheSameFailureCounter() throws Exception {
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Callable<Integer>> requests = IntStream.range(0, 8).<Callable<Integer>>mapToObj(index -> () -> {
                try {
                    customerAuthService.login(new CustomerLoginRequest(missingId, "wrong"));
                    return 200;
                } catch (InvalidCredentialsException ignored) {
                    return 401;
                } catch (LoginRateLimitException ignored) {
                    return 429;
                }
            }).toList();

            var results = executor.invokeAll(requests, 20, TimeUnit.SECONDS);
            var statuses = new ArrayList<Integer>();
            for (var result : results) statuses.add(result.get());
            assertThat(statuses).containsExactlyInAnyOrder(401, 401, 401, 401, 429, 429, 429, 429);
            assertThat(failures("CUSTOMER", missingId)).isEqualTo(5);
        }
    }

    private int failures(String role, String id) {
        return jdbc.queryForObject("""
                SELECT COALESCE(MAX(failed_attempts), 0) FROM auth_login_attempts WHERE role = ? AND login_id = ?
                """, Integer.class, role, id);
    }

    private ResultActions login(MockMvc mvc, String role, String id, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + role + "/login")
                .contentType("application/json")
                .content("""
                        {"loginId":"%s","password":"%s"}
                        """.formatted(id, password)));
    }
}
