package com.withwon.employee.compensation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.compensation.CompensationCalculationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.transaction.CompensationTargetTransaction;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.controller.AccountCalculationResponse;
import com.withwon.employee.compensation.controller.CalculateCompensationRequest;
import com.withwon.employee.compensation.controller.CalculateCompensationResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자율배상 배상액 계산(EMP-31, 직원-38). 계좌별 확정 피해 거래 합에서 환급금을 뗀 뒤, 직원이 정한 비율을 곱해 배상액을 낸다.
 * 계산일 뿐 심사 입력을 바꾸지 않아 사건 버전을 올리지 않는다(EMP-29/EMP-27과 달리 사건에 PESSIMISTIC_FORCE_INCREMENT를 쓰지 않음).
 *
 * <p>EMP-29 점검 결과(해당/비해당)는 계산에 쓰지 않는다(12-08 결정). 담당자가 점검 결과를 보고 배상비율로 직접 반영하며,
 * 점검 결과와 계산을 따로 다루게 하려는 것이다. 그래서 targetAmount는 늘 damageAmount와 같고, 판단이 덜 끝났어도 계산을 막지 않는다.
 * 계산 당시의 점검 결과는 참고 기록으로만 계산 행(check_results)에 남긴다.
 */
@Service
public class CompensationCalculationService {

    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";
    private static final String POLICY_VERSION = "1";

    private final ApplicationRepository applications;
    private final EmployeeIncidentAccessService access;
    private final TransactionRepository transactions;
    private final RefundResultRecordRepository refundResults;
    private final RefundCompletionService refundCompletion;
    private final ReviewHistory history;
    private final CompensationCalculationRepository calculations;
    private final ObjectMapper objectMapper;

    public CompensationCalculationService(ApplicationRepository applications, EmployeeIncidentAccessService access,
            TransactionRepository transactions, RefundResultRecordRepository refundResults,
            RefundCompletionService refundCompletion, ReviewHistory history,
            CompensationCalculationRepository calculations,
            ObjectMapper objectMapper) {
        this.applications = applications;
        this.access = access;
        this.transactions = transactions;
        this.refundResults = refundResults;
        this.refundCompletion = refundCompletion;
        this.history = history;
        this.calculations = calculations;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public CalculateCompensationResponse calculate(Long employeeId, Long applicationId,
            CalculateCompensationRequest request) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        if (!APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType())) {
            throw new ReviewRequestInvalidException("자율배상 신청 절차가 아닙니다: " + applicationId);
        }
        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        List<CompensationTargetTransaction> targets = transactions.findConfirmedCompensationTargets(incident.getId());
        Map<String, List<CompensationTargetTransaction>> byAccount = targets.stream()
                .collect(Collectors.groupingBy(this::accountKey, LinkedHashMap::new, Collectors.toList()));
        Map<String, RefundResultRecord> refundByAccount = refundResults
                .findAllByIncident_IdOrderByVersionNoDesc(incident.getId())
                .stream().collect(Collectors.toMap(r -> r.getFraudBankCode() + "/" + r.getFraudAccountNumber(), r -> r,
                        (a, b) -> a));
        boolean refundEnded = refundCompletion.isRefundRejectedOrWithdrawn(incident.getId());
        if (!byAccount.isEmpty() && !refundCompletion.isSatisfied(incident.getId())) {
            throw new ReviewRequestInvalidException("계좌별 환급액 자료가 확인되지 않아 배상액을 계산할 수 없습니다.");
        }

        // 계산에는 쓰지 않고, 계산 당시 판단을 기록으로 남기려고만 읽는다(클래스 설명 참고).
        Map<String, CompJudgeService.Status> latest = CompensationCheckResults.latest(history, incident.getId());

        List<AccountCalculationResponse> accountResponses = new ArrayList<>();
        BigDecimal eligibleAmount = BigDecimal.ZERO;
        BigDecimal allocatedRefundTotal = BigDecimal.ZERO;
        BigDecimal baseAmount = BigDecimal.ZERO;
        for (var entry : byAccount.entrySet()) {
            List<CompensationTargetTransaction> accountTxs = entry.getValue();
            BigDecimal damage = sum(accountTxs);
            BigDecimal target = damage;
            RefundResultRecord refund = refundByAccount.get(entry.getKey());
            // 환급이 반려·철회로 끝났으면 실제 등록값과 상관없이 뗄 환급금이 없다(직원-37).
            BigDecimal refundAmount = refundEnded || refund == null ? BigDecimal.ZERO : refund.getRefundAmount();
            BigDecimal allocated = damage.signum() == 0 ? BigDecimal.ZERO
                    : refundAmount.multiply(target).divide(damage, 0, RoundingMode.FLOOR);
            BigDecimal accountBase = target.subtract(allocated);

            eligibleAmount = eligibleAmount.add(target);
            allocatedRefundTotal = allocatedRefundTotal.add(allocated);
            baseAmount = baseAmount.add(accountBase);

            CompensationTargetTransaction first = accountTxs.getFirst();
            accountResponses
                    .add(new AccountCalculationResponse(first.getCounterpartyBank(), first.getCounterpartyAccount(),
                            damage.longValueExact(), target.longValueExact(), refundAmount.longValueExact(),
                            allocated.longValueExact(), accountBase.longValueExact()));
        }

        BigDecimal compensationAmount = baseAmount.multiply(request.rate()).divide(BigDecimal.valueOf(100), 0,
                RoundingMode.FLOOR);

        int nextVersionNo = calculations.findTopByApplication_IdOrderByVersionNoDesc(applicationId)
                .map(c -> c.getVersionNo() + 1).orElse(1);
        CompensationCalculation saved = calculations.save(new CompensationCalculation(application, employeeId,
                nextVersionNo,
                incident.getVersion(), eligibleAmount, allocatedRefundTotal, baseAmount, request.rate(),
                compensationAmount,
                toJson(latest), toJson(accountResponses), "배상비율 " + request.rate() + "% 적용 계산", POLICY_VERSION));

        return new CalculateCompensationResponse(saved.getId(), saved.getVersionNo(), saved.getPolicyVersion(),
                eligibleAmount.longValueExact(), allocatedRefundTotal.longValueExact(), baseAmount.longValueExact(),
                saved.getRate(), compensationAmount.longValueExact(), accountResponses, incident.getVersion(),
                incident.getVersion());
    }

    private String accountKey(CompensationTargetTransaction tx) {
        return tx.getCounterpartyBank() + "/" + tx.getCounterpartyAccount();
    }

    private BigDecimal sum(List<CompensationTargetTransaction> txs) {
        return txs.stream().map(CompensationTargetTransaction::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not serialize compensation calculation data.", exception);
        }
    }
}