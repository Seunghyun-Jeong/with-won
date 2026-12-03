package com.withwon.employee.report.controller;

import jakarta.validation.constraints.NotBlank;

/** 보고서 섹션 하나. 템플릿(직원-41)이 아직 없어 제목+본문만 받는 임시 모양이다. */
public record ReportSectionRequest(@NotBlank String heading, @NotBlank String content) {
}
