package com.withwon.employee.compensation.controller;

import com.withwon.integration.ai.dto.CheckItem;
import java.util.List;

/**
 * 점검 항목 한 줄(사건 범위 항목은 transactionId, incidentTransactionId가 null, 거래 범위 항목은 거래마다 한 줄).
 * incidentTransactionId는 EMP-29 저장 요청이 쓰는 값이다. employeeStatus는 EMP-29로 저장한 담당자 결과 중 가장 최근 값이고 저장한 적 없으면 null이다.
 */
public record CheckItemLineResponse(
        String itemCode,
        String kind,
        String scope,
        String name,
        Long transactionId,
        Long incidentTransactionId,
        String suggestedStatus,
        String employeeStatus,
        String answer,
        boolean answerMismatch,
        List<CheckItemReferenceResponse> references
) {

    /** suggestedStatus는 직원 화면에 보여 줄 AI 제안이다. 판정 결과(line.status)를 그대로 쓰지 않을 수 있어 따로 받는다. */
    public static CheckItemLineResponse from(CheckItem item, com.withwon.employee.compensation.service.CompJudgeService.Line line,
            Long incidentTransactionId, String suggestedStatus, String employeeStatus) {
        return new CheckItemLineResponse(
                item.code(), item.kind().name(), item.scope().name(), item.name(),
                line.txId(), incidentTransactionId, suggestedStatus, employeeStatus, line.answer(), line.answerMismatch(),
                line.tags().stream().map(CheckItemReferenceResponse::from).toList());
    }
}
