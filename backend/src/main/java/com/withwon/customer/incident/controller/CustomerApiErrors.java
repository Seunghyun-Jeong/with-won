package com.withwon.customer.incident.controller;

import com.withwon.customer.evidence.controller.AdditionalEvidenceNotAllowedException;
import com.withwon.customer.evidence.controller.EvidenceDeletionNotAllowedException;
import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.evidence.controller.UploadConfirmationConflictException;
import com.withwon.customer.evidence.service.InvalidApplicationDocumentsException;
import java.util.List;
import com.withwon.domain.notification.NotificationNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackages = "com.withwon.customer")
public class CustomerApiErrors {
    @ExceptionHandler(InvalidApplicationDocumentsException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    DocumentError invalidDocuments(InvalidApplicationDocumentsException exception) {
        return new DocumentError("INVALID_APPLICATION_DOCUMENTS", exception.issues());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorBody invalidRequest() {
        return new ErrorBody("INVALID_CUSTOMER_REQUEST");
    }

    @ExceptionHandler({EvidenceNotFoundException.class, NotificationNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ErrorBody unavailable() {
        return new ErrorBody("CUSTOMER_RESOURCE_NOT_FOUND");
    }

    @ExceptionHandler(EvidenceDeletionNotAllowedException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody evidenceConflict() {
        return new ErrorBody("EVIDENCE_DELETION_NOT_ALLOWED");
    }

    @ExceptionHandler(AdditionalEvidenceNotAllowedException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody additionalEvidenceConflict() {
        return new ErrorBody("ADDITIONAL_EVIDENCE_NOT_ALLOWED");
    }

    @ExceptionHandler(UploadConfirmationConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ErrorBody uploadConfirmationConflict(UploadConfirmationConflictException exception) {
        return new ErrorBody(exception.code());
    }

    record ErrorBody(String code) {}
    record DocumentError(String code, List<InvalidApplicationDocumentsException.Issue> issues) {}
}
