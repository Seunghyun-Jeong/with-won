package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 담당자의 AI 작업 요청이 작업 종류별 검증에 맞지 않음(EMP-06) */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class AiJobRequestInvalidException extends RuntimeException {

    public AiJobRequestInvalidException(String message) {
        super(message);
    }
}
