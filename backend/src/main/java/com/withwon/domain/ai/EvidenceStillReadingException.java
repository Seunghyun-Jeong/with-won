package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 사건 전체 범위로 재분석을 요청했는데 텍스트를 읽고 있는 서류가 있음(EMP-06). */
@ResponseStatus(HttpStatus.CONFLICT)
public class EvidenceStillReadingException extends RuntimeException {

    public EvidenceStillReadingException() {
        super("텍스트를 읽고 있는 서류가 있습니다. 서류 읽기가 끝난 뒤 다시 요청하세요.");
    }
}
