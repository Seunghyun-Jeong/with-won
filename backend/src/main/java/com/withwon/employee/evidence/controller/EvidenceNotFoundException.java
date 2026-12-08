package com.withwon.employee.evidence.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class EvidenceNotFoundException extends RuntimeException {

    public EvidenceNotFoundException() {
        super("Evidence not found.");
    }
}
