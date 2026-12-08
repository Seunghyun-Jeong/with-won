package com.withwon.employee.result.controller;

import jakarta.validation.constraints.NotNull;

public record ApplicationProgressRequest(@NotNull Long version) {
}
