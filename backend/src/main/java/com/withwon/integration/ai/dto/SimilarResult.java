package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * AI 고르기 결과. 성공하면 picks가 사례 번호 순이고 failure는 null, 실패하면 picks와 sentences가 null이고 failure에 이유를 담는다.
 * sentences는 LLM에 보낸 요약 문장의 목록이고 fragment 번호 i가 sentences[i-1]이다(근거를 사례와 문장 번호로 되돌리는 표).
 */
public record SimilarResult(List<Pick> picks, List<SentenceRef> sentences, LlmFailure failure, List<LlmCall> calls) {

    /** 고른 후보 하나. caseNo는 1부터 후보 순서, contrast는 비슷한데 결정이 갈린 사례 표시, differences는 현재 사건과 다른 점이다. */
    public record Pick(int caseNo, boolean contrast, FindingText reason, List<FindingText> differences) {
    }

    /** 보낸 요약 문장 하나. caseNo 0은 현재 사건이고, sentenceNo는 그 사건 요약 결과에서의 문장 번호(1부터)다. */
    public record SentenceRef(int caseNo, int sentenceNo) {
    }
}
