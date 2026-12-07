package com.withwon.integration.ai.dto;

import java.util.Map;

/** 서류 내용 확인 요청. evidenceVersionId는 고객이 화면에서 본 서류 버전이고, values는 칸 key별로 확인한 값이다. */
public record ConfirmationRequest(Long evidenceVersionId, Map<String, String> values) {
}
