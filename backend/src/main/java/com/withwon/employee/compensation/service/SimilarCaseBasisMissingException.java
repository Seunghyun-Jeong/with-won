package com.withwon.employee.compensation.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 이 사건의 자율배상 신청이나 점검 결과가 없어 비교할 기준이 없을 때. 빈 결과로 넘기지 않고 409로 드러낸다. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SimilarCaseBasisMissingException extends RuntimeException {

    public SimilarCaseBasisMissingException(String message) {
        super(message);
    }
}
