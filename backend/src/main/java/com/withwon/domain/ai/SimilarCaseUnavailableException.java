package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 비슷한 사례 AI 설명을 만들 수 없음: 현재 사건의 태깅 결과가 없거나, 비교할 사례가 없거나, 비교할 사건의 요약 결과가 없음. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SimilarCaseUnavailableException extends RuntimeException {

    public SimilarCaseUnavailableException(String message) {
        super(message);
    }
}
