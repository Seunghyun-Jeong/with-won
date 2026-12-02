package com.withwon.employee.compensation.controller;

import com.withwon.integration.ai.dto.CheckItem;
import java.util.List;

/**
 * 점검 항목 한 줄(사건 범위 항목은 transactionId=null, 거래 범위 항목은 거래마다 한 줄). employeeStatus는 담당자가 확정한 값인데
 * EMP-29(점검 결과 저장)가 아직 없어 지금은 항상 null이다 — EMP-29가 생기면 저장된 값을 채운다.
 */
public record CheckItemLineResponse(
        String itemCode,
        String kind,
        String scope,
        String name,
        Long transactionId,
        String suggestedStatus,
        String employeeStatus,
        String answer,
        boolean answerMismatch,
        List<CheckItemReferenceResponse> references
) {

    public static CheckItemLineResponse from(CheckItem item, com.withwon.employee.compensation.service.CompJudgeService.Line line) {
        return new CheckItemLineResponse(
                item.code(), item.kind().name(), item.scope().name(), item.name(),
                line.txId(), line.status().name(), null, line.answer(), line.answerMismatch(),
                line.tags().stream().map(CheckItemReferenceResponse::from).toList());
    }
}
