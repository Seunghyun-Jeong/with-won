package com.withwon.employee.supplement.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

public record CreateSupplementRequestRequest(
        @NotEmpty List<Long> applicationIds,
        @NotBlank String title,
        @NotBlank String message,
        List<String> requestedItems,
        LocalDateTime dueDate,
        @NotNull Long version
) {
}
