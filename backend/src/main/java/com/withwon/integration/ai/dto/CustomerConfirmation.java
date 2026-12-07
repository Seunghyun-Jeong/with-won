package com.withwon.integration.ai.dto;

import java.time.LocalDateTime;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * 고객이 서류 내용을 확인한 결과. evidence_versions.customer_confirmation JSON과 조회 응답이 이 모양 그대로다.
 * OCR 원래 값은 담지 않는다(extracted_chunks에 있다). edited는 확인 시점의 OCR 값과 달라서 고객이 고치거나 채운 칸이다.
 */
public record CustomerConfirmation(LocalDateTime confirmedAt, List<Field> fields) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 저장된 JSON을 읽는다. 확인하지 않은 서류(null)는 null이다. */
    public static CustomerConfirmation fromJson(String json) {
        return json == null ? null : JSON.readValue(json, CustomerConfirmation.class);
    }

    public String toJson() {
        return JSON.writeValueAsString(this);
    }

    public record Field(String key, String label, String value, boolean edited) {
    }
}
