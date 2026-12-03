package com.withwon.employee.report.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record PatchReportRequest(
        @NotEmpty @Valid List<ReportSectionRequest> sections,
        String reason,
        @NotNull Long version
) {
}
