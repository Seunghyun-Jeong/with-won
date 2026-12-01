package com.withwon.domain.review;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 검토 대상의 지금 상태에서는 그 동작을 할 수 없음(EMP-09). 대기 중이 아닌 변경안, 이미 고쳐진 타임라인 행 등 */
@ResponseStatus(HttpStatus.CONFLICT)
public class ReviewStateConflictException extends RuntimeException {

    public ReviewStateConflictException(String message) {
        super(message);
    }
}
