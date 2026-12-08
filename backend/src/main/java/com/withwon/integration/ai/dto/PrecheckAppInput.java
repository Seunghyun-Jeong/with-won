package com.withwon.integration.ai.dto;

import com.withwon.domain.transaction.OutgoingTransactionProjection;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 서류 값과 비교하는 앱 입력: 로그인 고객의 이름과 계좌, 사건에 고른 출금 거래. 고른 거래가 없으면 selected가 빈 목록이고
 * 그때는 이체 비교를 하지 않는다(거래를 고르기 전에도 서류를 올릴 수 있어서).
 */
public record PrecheckAppInput(String customerName, List<String> customerAccounts, List<SelectedTransfer> selected) {

    public record SelectedTransfer(String bank, String account, long amount, LocalDateTime at) {
    }

    public static PrecheckAppInput of(CaseKnown known, List<OutgoingTransactionProjection> selected) {
        return new PrecheckAppInput(known.victimName(), known.victimAccounts(), selectedTransfers(selected));
    }

    public static List<SelectedTransfer> selectedTransfers(List<OutgoingTransactionProjection> selected) {
        return selected.stream()
                .map(t -> new SelectedTransfer(t.getCounterpartyBank(), t.getCounterpartyAccount(), t.getAmount().longValueExact(),
                        t.getOccurredAt())).toList();
    }
}
