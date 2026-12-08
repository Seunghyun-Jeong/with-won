package com.withwon.employee.transaction.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class TransactionAlreadyConfirmedException extends RuntimeException {

    public TransactionAlreadyConfirmedException() {
        super("One or more transactions are already confirmed on another incident.");
    }
}
