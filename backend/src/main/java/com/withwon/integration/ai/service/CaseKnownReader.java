package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.CaseKnown;
import org.springframework.stereotype.Component;

/**
 * 사건의 보유 정보(CaseKnown: 피해자 이름, 전화, 계좌, 원장 받는 계좌와 예금주 등)를 조회하는 한 곳이다.
 * 아직 조회하지 않고 예외를 던진다. 빈 값으로 조용히 넘기면 보유 정보의 이름과 계좌가 가명 라벨로 안 바뀐 채 LLM으로 나가므로
 * 마스킹 전에 드러나게 실패시킨다. 연동 작업에서 customers, accounts, 원장으로 채운다.
 */
@Component
public class CaseKnownReader {

    public CaseKnown read(long incidentId) {
        throw new UnsupportedOperationException("보유 정보 조회가 아직 구현되지 않았습니다. 연동 작업에서 customers, accounts, 원장으로 채웁니다.");
    }
}
