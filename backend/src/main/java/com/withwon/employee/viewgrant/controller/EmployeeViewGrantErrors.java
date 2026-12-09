package com.withwon.employee.viewgrant.controller;

import com.withwon.domain.incident.ViewGrantRequestInvalidException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 요청이 거절된 이유를 요청 화면에 그대로 보이려고 문구를 본문에 담는다. 본문 모양은 EmployeeAnalysisErrors와 같다. */
@RestControllerAdvice(basePackages = "com.withwon.employee.viewgrant")
public class EmployeeViewGrantErrors {
    @ExceptionHandler(ViewGrantRequestInvalidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorBody invalidRequest(ViewGrantRequestInvalidException exception) {
        return new ErrorBody("VIEW_GRANT_REQUEST_INVALID", exception.getMessage());
    }

    record ErrorBody(String code, String message) {}
}
