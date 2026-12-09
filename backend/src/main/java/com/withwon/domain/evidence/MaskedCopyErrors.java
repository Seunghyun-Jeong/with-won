package com.withwon.domain.evidence;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 직원과 고객이 같은 본문({code, reason, message})으로 사본 없음을 알린다. 처리하지 않으면 /error로 가서 401이 된다. */
@RestControllerAdvice(basePackages = {"com.withwon.customer", "com.withwon.employee.evidence"})
public class MaskedCopyErrors {

    @ExceptionHandler(MaskedCopyNotReadyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody maskedCopyNotReady(MaskedCopyNotReadyException exception) {
        return new ErrorBody(MaskedCopyNotReadyException.CODE, exception.reason().name(), exception.getMessage());
    }

    record ErrorBody(String code, String reason, String message) {}
}
