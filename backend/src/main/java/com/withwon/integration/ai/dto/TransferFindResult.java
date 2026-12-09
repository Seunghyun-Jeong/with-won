package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * 이체 찾기 작업 결과. 성공하면 검증을 통과한 transfers(없을 수 있음)와 failure null이고, 실패하면 transfers가 빈 목록이고 failure에 종류와 이유를 담는다.
 * calls는 성공, 실패와 상관없이 호출한 순서대로의 호출 기록이다.
 */
public record TransferFindResult(List<FoundTransfer> transfers, LlmFailure failure, List<LlmCall> calls) {
}
