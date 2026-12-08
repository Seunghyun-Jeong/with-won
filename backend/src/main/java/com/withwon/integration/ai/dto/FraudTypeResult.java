package com.withwon.integration.ai.dto;

import com.withwon.domain.incident.FraudType;
import java.util.List;

/**
 * 사건 분류(수법) 작업 결과. 성공하면 fraudType과 reason(그 수법이라고 본 이유, 근거 검증을 거친 finding)이 있고 failure는 null,
 * 실패하면 둘 다 null이고 failure에 종류와 이유를 담는다(직원-8). calls는 성공, 실패와 상관없이 호출한 순서대로의 호출 기록이다.
 */
public record FraudTypeResult(FraudType fraudType, FindingText reason, LlmFailure failure, List<LlmCall> calls) {
}
