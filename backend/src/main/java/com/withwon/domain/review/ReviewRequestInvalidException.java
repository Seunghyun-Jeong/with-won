package com.withwon.domain.review;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 검토 저장 요청의 값이 틀림(EMP-09). action이 종류에 맞지 않거나, 필수 값이 없거나, 근거가 서류에 없을 때 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ReviewRequestInvalidException extends RuntimeException {

    public ReviewRequestInvalidException(String message) {
        super(message);
    }
}
