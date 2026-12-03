package com.withwon.customer.incident.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 고객 요청 값이 규칙에 맞지 않음. 전역 예외 처리가 없어 IllegalArgumentException만으로는 400이 되지 않으므로 상태 코드를 붙여 둔다. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class CustomerRequestInvalidException extends IllegalArgumentException {

    public CustomerRequestInvalidException(String message) {
        super(message);
    }
}
