package com.withwon.employee.review.controller;

import jakarta.validation.constraints.NotBlank;

public record CreateNoteRequest(
        @NotBlank String content
) {
}
