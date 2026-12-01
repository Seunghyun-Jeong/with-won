package com.withwon.auth;

import java.time.LocalDateTime;

public record SessionResponse(
        Long userId,
        String role,
        AuthSessionService.SessionProfile profile,
        LocalDateTime idleExpiresAt
) {
}
