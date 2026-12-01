package com.withwon.employee.assignment.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class IncidentAlreadyAssignedException extends RuntimeException {

    public IncidentAlreadyAssignedException() {
        super("Incident is already assigned to another employee or is not receivable for assignment.");
    }
}
