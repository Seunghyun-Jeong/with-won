package com.withwon.auth;

import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class AuthSessionService {

    private final AuthSessionRepository authSessionRepository;
    private final JwtTokenService jwtTokenService;
    private final Clock clock;
    private final long idleTimeoutSeconds;

    @Autowired
    public AuthSessionService(AuthSessionRepository authSessionRepository,
                              JwtTokenService jwtTokenService,
                              @Value("${withwon.auth.session-idle-seconds:3600}") long idleTimeoutSeconds) {
        this(authSessionRepository, jwtTokenService, Clock.systemUTC(), idleTimeoutSeconds);
    }

    AuthSessionService(AuthSessionRepository authSessionRepository,
                       JwtTokenService jwtTokenService,
                       Clock clock) {
        this(authSessionRepository, jwtTokenService, clock, 3600);
    }

    AuthSessionService(AuthSessionRepository authSessionRepository,
                       JwtTokenService jwtTokenService,
                       Clock clock,
                       long idleTimeoutSeconds) {
        this.authSessionRepository = authSessionRepository;
        this.jwtTokenService = jwtTokenService;
        this.clock = clock;
        if (idleTimeoutSeconds <= 0) {
            throw new IllegalArgumentException("Session idle timeout must be positive.");
        }
        this.idleTimeoutSeconds = idleTimeoutSeconds;
    }

    @Transactional
    public SessionPrincipal authenticate(String accessToken) {
        JwtTokenService.JwtClaims claims = jwtTokenService.verify(accessToken);
        AuthSession session = authSessionRepository
                .findByTokenHashAndRevokedAtIsNull(sha256(accessToken))
                .filter(found -> found.isActiveAt(LocalDateTime.now(clock)))
                .filter(found -> found.matches(claims.userId(), claims.role()))
                .orElseThrow(InvalidTokenException::new);

        session.touch(LocalDateTime.now(clock));
        return new SessionPrincipal(
                claims.userId(), claims.role(),
                new SessionProfile(session.getProfileName(), session.getProfileLoginId()),
                session.getLastActivityAt().plusSeconds(idleTimeoutSeconds));
    }

    @Transactional
    public void logout(String accessToken) {
        authSessionRepository.findByTokenHashAndRevokedAtIsNull(sha256(accessToken))
                .ifPresent(session -> session.revoke(LocalDateTime.now(clock)));
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(String.format("%02x", item));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    public record SessionPrincipal(Long userId, String role,
                                   SessionProfile profile, LocalDateTime idleExpiresAt) {
        public SessionPrincipal(Long userId, String role) {
            this(userId, role, null, null);
        }
    }

    public record SessionProfile(String name, String loginId) {
    }
}
