package com.withwon.integration.ai.dto;

/**
 * LLM이 찾고 코드가 검증한 이체 한 건(TransferFindService). 코드 정규식이 놓친 이체를 채우는 값이다.
 * bank는 고른 거래의 은행이고(LLM에서 받지 않음), seq는 근거 줄 번호다.
 */
public record FoundTransfer(String bank, String account, long amount, int seq) {
}
