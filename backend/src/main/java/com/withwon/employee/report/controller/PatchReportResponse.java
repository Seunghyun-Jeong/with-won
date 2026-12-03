package com.withwon.employee.report.controller;

import java.time.LocalDateTime;

public record PatchReportResponse(Long reportId, int reportVersion, LocalDateTime updatedAt, Long version) {
}
