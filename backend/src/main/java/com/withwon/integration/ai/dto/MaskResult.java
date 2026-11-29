package com.withwon.integration.ai.dto;

import java.util.List;

/** texts: fragment와 같은 순서의 마스킹된 텍스트(실패 fragment는 null). labels: 기존 매핑 테이블에 이번에 새로 매긴 것을 끝에 붙인 전체. */
public record MaskResult(List<String> texts, List<MaskLabel> labels) {
}
