package com.withwon.domain.incident;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 열람 권한 요청의 값이 틀림. 내 담당 사건이거나, 열람 자료가 비었거나, 사유가 없거나, 종료일이 지났을 때 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ViewGrantRequestInvalidException extends RuntimeException {

    public ViewGrantRequestInvalidException(String message) {
        super(message);
    }
}
