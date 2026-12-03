package com.withwon.customer.incident.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

/** CUS-04 자율배상 신청서 답. form_data의 compensationForm 키에 이 모양 그대로 저장한다. */
public record CompensationFormRequest(
        LocalDateTime firstRecognizedAt,
        String incidentDescription,
        String additionalNotes,
        @NotBlank String schemaVersion,
        @NotNull List<@Valid @NotNull AnswerEntry> answers
) {

    public record AnswerEntry(@NotBlank String itemCode, @NotBlank String answer) {
    }
}
