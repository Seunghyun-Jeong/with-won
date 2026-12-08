package com.withwon.domain.refund;

import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 환급 결과 등록 완료 여부를 한 곳에서 판단한다(EMP-27/29/31/32, 직원-37). "필요한 계좌"는 이 사건에서 확정된 출금 거래의
 * 받는 계좌 집합이고(환급·자율배상 둘 다 같은 집합을 본다), 그 계좌가 전부 등록돼야 완료다. 개수만 비교하면 같은 계좌를
 * 중복 등록했을 때 다른 계좌가 빠져도 완료로 잘못 판정할 수 있어 계좌 자체를 집합으로 비교한다.
 */
@Service
public class RefundCompletionService {

    private static final String APPLICATION_TYPE_REFUND = "REFUND";

    private final TransactionRepository transactions;
    private final RefundResultRecordRepository refundResults;
    private final ApplicationRepository applications;

    public RefundCompletionService(TransactionRepository transactions, RefundResultRecordRepository refundResults,
            ApplicationRepository applications) {
        this.transactions = transactions;
        this.refundResults = refundResults;
        this.applications = applications;
    }

    /** 환급 결과가 계좌별로 다 등록됐는지(정보용). 반려·철회로 끝난 경우도 "다 등록되진 않음"으로 그대로 본다. */
    @Transactional(readOnly = true)
    public boolean isCompleted(long incidentId) {
        Set<String> required = transactions.findConfirmed(incidentId).stream().map(this::key).collect(Collectors.toSet());
        if (required.isEmpty()) {
            return false;
        }
        Set<String> registered = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incidentId).stream()
                .map(r -> key(r.getFraudBankCode(), r.getFraudAccountNumber())).collect(Collectors.toSet());
        return registered.containsAll(required);
    }

    /**
     * 자율배상 계산·승인을 더 진행해도 되는지(EMP-31/32 게이트). 환급금이 확정되고 등록이 다 됐거나, 환급이 반려·철회로 끝나
     * 더 등록할 게 없는 경우(직원-37 "환급금을 0으로 본다")에 true다.
     */
    @Transactional(readOnly = true)
    public boolean isSatisfied(long incidentId) {
        var refund = applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(a -> APPLICATION_TYPE_REFUND.equals(a.getApplicationType())).findFirst();
        if (refund.isEmpty()) return isCompleted(incidentId);
        String status = refund.get().getStatus();
        if ("REJECTED".equals(status) || "WITHDRAWN".equals(status)) return true;
        return ("REFUND_CONFIRMED".equals(status) || "BRANCH_PAID".equals(status) || "REFUNDED".equals(status))
                && isCompleted(incidentId);
    }

    /** 환급이 반려·철회로 끝났으면 실제 등록값과 상관없이 뗄 환급금이 없다(직원-37). 계산에서 환급금을 0으로 쓸 때도 이 값을 쓴다. */
    @Transactional(readOnly = true)
    public boolean isRefundRejectedOrWithdrawn(long incidentId) {
        return applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(a -> APPLICATION_TYPE_REFUND.equals(a.getApplicationType()))
                .anyMatch(a -> "REJECTED".equals(a.getStatus()) || "WITHDRAWN".equals(a.getStatus()));
    }

    private String key(OutgoingTransactionProjection tx) {
        return key(tx.getCounterpartyBank(), tx.getCounterpartyAccount());
    }

    private String key(String bankCode, String accountNumber) {
        return bankCode + "/" + accountNumber;
    }
}
