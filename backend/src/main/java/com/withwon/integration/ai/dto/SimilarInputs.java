package com.withwon.integration.ai.dto;

import java.util.List;

/** AI 비교 설명 작업의 입력 전체: 현재 사건과 유사도 상위 3건(점수 순서). 작업 request_data의 모양이다. */
public record SimilarInputs(SimilarInput current, List<SimilarInput> cases) {
}
