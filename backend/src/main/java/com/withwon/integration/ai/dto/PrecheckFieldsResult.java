package com.withwon.integration.ai.dto;

import java.util.List;
import java.util.Set;

/**
 * 필수 칸 확인(PrecheckFieldsService) 결과. 성공하면 filled에 "채워져 있고 근거가 검증된" 칸 이름이 있고 failure는 null,
 * 실패하면 filled는 null이고 failure에 종류와 이유를 담는다. calls는 성공, 실패와 상관없이 호출 기록이다.
 */
public record PrecheckFieldsResult(Set<String> filled, LlmFailure failure, List<LlmCall> calls) {
}
