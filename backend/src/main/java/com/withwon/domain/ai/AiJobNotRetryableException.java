package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class AiJobNotRetryableException extends RuntimeException {

    public AiJobNotRetryableException(String message) {
        super(message);
    }
}
