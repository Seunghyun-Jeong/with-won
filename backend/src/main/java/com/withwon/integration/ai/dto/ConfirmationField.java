package com.withwon.integration.ai.dto;

/**
 * 서류에서 읽은 칸 하나(고객이 확인하고 고치는 칸). value는 못 읽으면 null이고, seq는 근거 줄 번호이며 못 읽으면 null이다.
 * required는 비어 있으면 확인할 수 없는 칸이다. 칸 목록과 필수 여부의 주인은 ConfirmationFields다.
 */
public record ConfirmationField(String key, String label, String value, boolean required, Integer seq) {
}
