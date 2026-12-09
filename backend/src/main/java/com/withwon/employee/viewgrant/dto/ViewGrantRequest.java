package com.withwon.employee.viewgrant.dto;

import java.time.LocalDate;
import java.util.List;

public record ViewGrantRequest(List<String> scope, LocalDate viewUntil, String reason) {
}
