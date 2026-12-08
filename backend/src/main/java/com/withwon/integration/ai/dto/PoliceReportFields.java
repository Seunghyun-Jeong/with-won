package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * 사건사고사실확인원의 OCR 줄에서 뽑은 값. 못 찾은 값은 null이다(FormFieldExtractor.policeReport).
 * victimAccount와 transfers는 사고개요 문장에서 읽는다.
 */
public record PoliceReportFields(Found<String> issueNumber, Found<String> issuer, Found<String> name,
        Found<String> caseNumber, Found<Long> damageAmount, Found<String> victimAccount, List<PoliceTransfer> transfers) {

    /**
     * 사고개요의 이체 묶음 하나("은행 계좌(예금주 이름)로 N회 합계 X원"). seq는 은행 이름이 시작하는 줄이다.
     * 묶음의 금액은 그 계좌로 보낸 합계이고, "N회"가 없으면 한 번(count 1)이라고 적힌 것이다.
     */
    public record PoliceTransfer(int seq, String bank, String account, String holder, int count, long amount) {
    }
}
