package com.withwon.employee.analysis.controller;

import com.withwon.domain.ai.AiJobRequestInvalidException;
import com.withwon.domain.ai.EvidenceStillReadingException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 재분석 요청이 거절된 이유를 담당자 화면에 그대로 보이려고 이 두 예외만 문구를 본문에 담는다. */
@RestControllerAdvice(basePackages = "com.withwon.employee.analysis")
public class EmployeeAnalysisErrors {
    @ExceptionHandler(AiJobRequestInvalidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorBody invalidRequest(AiJobRequestInvalidException exception) {
        return new ErrorBody("AI_JOB_REQUEST_INVALID", exception.getMessage());
    }

    @ExceptionHandler(EvidenceStillReadingException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody stillReading(EvidenceStillReadingException exception) {
        return new ErrorBody("EVIDENCE_STILL_READING", exception.getMessage());
    }

    record ErrorBody(String code, String message) {}
}
