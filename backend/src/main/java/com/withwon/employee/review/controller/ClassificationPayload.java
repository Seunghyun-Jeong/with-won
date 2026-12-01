package com.withwon.employee.review.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** CLASSIFICATION payload. documentType이 domain.evidence.DocumentType 목록에 있는지는 서비스가 확인한다. */
public record ClassificationPayload(@NotNull Long evidenceFileId, @NotBlank String documentType) implements ReviewPayload {
}
