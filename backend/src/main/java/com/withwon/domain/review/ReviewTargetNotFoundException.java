package com.withwon.domain.review;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 검토 대상(타임라인 행, 서류 파일, 서류 버전, 불일치)이 없거나 다른 사건의 것임(EMP-09) */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ReviewTargetNotFoundException extends RuntimeException {

    public ReviewTargetNotFoundException(String message) {
        super(message);
    }
}
