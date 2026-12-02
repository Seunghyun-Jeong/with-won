package com.withwon.domain.amendment;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 이미 APPROVED/REJECTED로 결정된 변경 요청을 다시 결정하려 할 때(EMP-25) */
@ResponseStatus(HttpStatus.CONFLICT)
public class AmendmentRequestAlreadyDecidedException extends RuntimeException {

    public AmendmentRequestAlreadyDecidedException() {
        super("Amendment request was already decided.");
    }
}
