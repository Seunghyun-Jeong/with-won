package com.withwon.employee.review.controller;

import jakarta.validation.constraints.NotNull;

/** AI_CHANGE payload. changeId는 변경안인 분석 결과 버전 id이고, 승인인지 무시인지는 action이 정한다. */
public record AiChangePayload(@NotNull Long changeId) implements ReviewPayload {
}
