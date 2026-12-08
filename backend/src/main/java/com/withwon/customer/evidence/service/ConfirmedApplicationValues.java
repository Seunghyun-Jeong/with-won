package com.withwon.customer.evidence.service;

import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.withwon.integration.ai.service.ConfirmationFields;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 고객이 확인한 서류 값(customer_confirmation)을 신청서 미리보기 값에 먼저 쓰고, 그 칸이 비었을 때만 정규식 값을 남긴다.
 * 확인 칸의 key를 신청서 칸으로 옮기는 매핑이 여기 한 곳에 있다(칸 정의는 ConfirmationFields).
 */
final class ConfirmedApplicationValues {

    private ConfirmedApplicationValues() {
    }

    /** 신청서 확인 값이 여러 장이면 앞 서류의 값을 먼저 쓰고 이체는 모두 모은다. */
    static Relief relief(Relief extracted, List<Transfer> policeTransfers, List<CustomerConfirmation> confirmations) {
        if (confirmations.isEmpty()) return extracted;
        var holders = new ArrayList<>(extracted.transfers());
        holders.addAll(policeTransfers);
        var confirmedTransfers = new ArrayList<Transfer>();
        confirmations.forEach(confirmation -> confirmedTransfers.addAll(transfers(confirmation, holders)));
        var transfers = confirmedTransfers.isEmpty() ? extracted.transfers() : confirmedTransfers.stream().distinct().toList();
        return new Relief(first(confirmations, "name", extracted.name()), extracted.birth(), extracted.mobile(), extracted.email(),
                extracted.address(), first(confirmations, "victimBank", extracted.debitBank()),
                first(confirmations, "victimAccount", extracted.debitAccount()), extracted.branch(), extracted.refundBank(),
                extracted.refundAccount(), extracted.refundHolder(), extracted.narrative(), transfers);
    }

    static Police police(Police extracted, List<CustomerConfirmation> confirmations) {
        if (confirmations.isEmpty()) return extracted;
        String agency = first(confirmations, "issuer", null);
        return new Police(agency == null ? extracted.agency() : ApplicationEvidenceExtractor.agencyOf(agency), extracted.reportDate(),
                first(confirmations, "caseNumber", extracted.reportNumber()), extracted.narrative(), extracted.debitAccount(),
                extracted.singleTransfers());
    }

    private static String first(List<CustomerConfirmation> confirmations, String key, String fallback) {
        for (CustomerConfirmation confirmation : confirmations) {
            String value = value(confirmation, key);
            if (value != null) return value;
        }
        return fallback;
    }

    private static String value(CustomerConfirmation confirmation, String key) {
        return confirmation.fields().stream().filter(field -> field.key().equals(key))
                .map(CustomerConfirmation.Field::value).filter(Objects::nonNull).map(String::strip)
                .filter(value -> !value.isEmpty()).findFirst().orElse(null);
    }

    /** 이체 번호를 1부터 올리며 읽는다. 확인 값에는 예금주가 없어서 같은 계좌의 정규식 예금주를 붙인다. */
    private static List<Transfer> transfers(CustomerConfirmation confirmation, List<Transfer> holders) {
        var transfers = new ArrayList<Transfer>();
        for (int no = 1; ; no++) {
            String prefix = "transfer" + no;
            boolean present = confirmation.fields().stream().anyMatch(field -> field.key().startsWith(prefix));
            if (!present) return transfers;
            String amount = value(confirmation, prefix + "Amount");
            if (amount == null) continue;
            String account = Objects.toString(value(confirmation, prefix + "Account"), "");
            String at = value(confirmation, prefix + "At");
            transfers.add(new Transfer(at == null ? "" : LocalDateTime.parse(at, ConfirmationFields.AT).toString(),
                    Objects.toString(value(confirmation, prefix + "Bank"), ""), account, holderOf(holders, account), Long.parseLong(amount)));
        }
    }

    private static String holderOf(List<Transfer> holders, String account) {
        String digits = AccountNumbers.digits(account);
        if (digits.isBlank()) return "";
        return holders.stream().filter(transfer -> !transfer.holder().isBlank())
                .filter(transfer -> AccountNumbers.digits(transfer.account()).equals(digits))
                .map(Transfer::holder).findFirst().orElse("");
    }
}
