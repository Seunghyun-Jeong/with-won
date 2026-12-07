package com.withwon.customer.evidence.service;

import com.withwon.domain.evidence.DocumentType;
import java.util.List;

public final class InvalidApplicationDocumentsException extends RuntimeException {
    private final List<Issue> issues;

    public InvalidApplicationDocumentsException(List<Issue> issues) {
        super("One or more application documents need attention.");
        this.issues = List.copyOf(issues);
    }

    public List<Issue> issues() {
        return issues;
    }

    public record Issue(DocumentType documentType, Long evidenceFileId, String fileName, String code, String message) {}
}
