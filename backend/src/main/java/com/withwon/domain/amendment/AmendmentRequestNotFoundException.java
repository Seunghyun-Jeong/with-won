package com.withwon.domain.amendment;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class AmendmentRequestNotFoundException extends RuntimeException {

    public AmendmentRequestNotFoundException() {
        super("Amendment request was not found.");
    }
}
