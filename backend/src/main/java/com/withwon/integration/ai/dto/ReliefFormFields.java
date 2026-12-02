package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * 피해구제신청서(시행령 별지 제1호서식)의 OCR 줄에서 뽑은 값. 못 찾은 값은 null이다(FormFieldExtractor.reliefForm).
 * 이름, 피해자 계좌와 은행은 처음 찾은 쪽의 값이다.
 */
public record ReliefFormFields(Found<String> name, Found<String> victimAccount, Found<String> victimBank,
        List<ReliefFormTransfer> transfers) {

    /**
     * 쪽마다 사기이용계좌 한 곳이고, 그 쪽에 거래가 하나 적힌다. 쪽의 금액은 그 사기 계좌로 보낸 합계이고(과거 사건 서식은 "합계 X원 (N건)"),
     * 일시는 그중 첫 거래다. 그래서 앱에서 고른 거래와 비교할 때 금액은 계좌별 합계, 시각은 계좌별 첫 거래와 맞춘다.
     */
    public record ReliefFormTransfer(int page, Found<String> bank, Found<String> account, Found<String> holder,
            Found<java.time.LocalDateTime> at, Found<Long> amount) {
    }
}
