package com.withwon.domain.incident;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.FORBIDDEN)
public class IncidentNotAssignedException extends RuntimeException {

    public IncidentNotAssignedException() {
        super("Incident is not assigned to the employee.");
    }
}
