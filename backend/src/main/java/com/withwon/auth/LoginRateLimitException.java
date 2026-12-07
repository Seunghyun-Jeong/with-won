package com.withwon.auth;

class LoginRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    LoginRateLimitException(long retryAfterSeconds) {
        super("로그인 시도가 많아요. 잠시 후 다시 시도해 주세요.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
