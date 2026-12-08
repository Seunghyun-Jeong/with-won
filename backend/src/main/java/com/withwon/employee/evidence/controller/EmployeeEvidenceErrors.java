package com.withwon.employee.evidence.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 직원 서류 열람에서 사본이 없을 때, 화면이 원인을 가릴 수 있게 코드와 문구를 본문에 담는다. */
@RestControllerAdvice(basePackages = "com.withwon.employee.evidence")
public class EmployeeEvidenceErrors {

    @ExceptionHandler(MaskedCopyNotReadyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody maskedCopyNotReady(MaskedCopyNotReadyException exception) {
        return new ErrorBody(MaskedCopyNotReadyException.CODE, exception.getMessage());
    }

    record ErrorBody(String code, String message) {}
}
