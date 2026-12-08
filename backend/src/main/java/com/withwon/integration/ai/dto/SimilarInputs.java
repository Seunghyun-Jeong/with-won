package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * AI 고르기 작업의 입력 전체: 현재 사건, 현재 사건의 해당 항목 코드(정렬됨), 후보(점수 순서, 사례 번호가 된다). 작업 request_data의 모양이다.
 * 현재 사건의 해당 항목은 확정값 우선, 없으면 제안값으로 정한 것이라 사건 값이 아니라 요청 때 굳힌 입력이다.
 */
public record SimilarInputs(SimilarInput current, List<String> currentItemCodes, List<SimilarInput> candidates) {
}
