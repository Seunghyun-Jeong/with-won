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
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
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
 * 자율배상 배상액 계산(EMP-31, 직원-38). 계좌별로 "피해 거래 합"(damageAmount)과 EMP-29 점검 결과로 제외되지 않은
 * "대상 거래 합"(targetAmount)을 나눠 환급금을 거래 몫만큼 뗀 뒤, 비율을 곱해 배상액을 낸다. 계산일 뿐 심사 입력을 바꾸지 않아
 * 사건 버전을 올리지 않는다(EMP-29/EMP-27과 달리 사건에 PESSIMISTIC_FORCE_INCREMENT를 쓰지 않음).
 */
@Service
public class CompensationCalculationService {

    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";
    private static final String REVIEW_TYPE = "COMPENSATION_CHECK";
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
            RefundCompletionService refundCompletion, ReviewHistory history, CompensationCalculationRepository calculations,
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
    public CalculateCompensationResponse calculate(Long employeeId, Long applicationId, CalculateCompensationRequest request) {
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
        Map<String, RefundResultRecord> refundByAccount = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incident.getId())
                .stream().collect(Collectors.toMap(r -> r.getFraudBankCode() + "/" + r.getFraudAccountNumber(), r -> r, (a, b) -> a));
        boolean refundEnded = refundCompletion.isRefundRejectedOrWithdrawn(incident.getId());
        if (!byAccount.isEmpty() && !refundCompletion.isSatisfied(incident.getId())) {
            throw new ReviewRequestInvalidException("환급 결과가 모두 등록되지 않아 배상액을 계산할 수 없습니다.");
        }

        Map<String, CompJudgeService.Status> latest = latestResults(incident.getId());
        boolean incidentExcluded = CheckItems.ALL.stream()
                .filter(item -> item.kind() == CheckItem.Kind.EXCLUSION && item.scope() == CheckItem.Scope.INCIDENT)
                .anyMatch(item -> latest.get(item.code()) == CompJudgeService.Status.APPLIES);

        List<AccountCalculationResponse> accountResponses = new ArrayList<>();
        BigDecimal eligibleAmount = BigDecimal.ZERO;
        BigDecimal allocatedRefundTotal = BigDecimal.ZERO;
        BigDecimal baseAmount = BigDecimal.ZERO;
        for (var entry : byAccount.entrySet()) {
            List<CompensationTargetTransaction> accountTxs = entry.getValue();
            BigDecimal damage = sum(accountTxs);
            BigDecimal target = incidentExcluded ? BigDecimal.ZERO : sum(targetTxs(accountTxs, latest));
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
            accountResponses.add(new AccountCalculationResponse(first.getCounterpartyBank(), first.getCounterpartyAccount(),
                    damage.longValueExact(), target.longValueExact(), refundAmount.longValueExact(),
                    allocated.longValueExact(), accountBase.longValueExact()));
        }

        BigDecimal compensationAmount = baseAmount.multiply(request.rate()).divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR);

        int nextVersionNo = calculations.findTopByApplication_IdOrderByVersionNoDesc(applicationId)
                .map(c -> c.getVersionNo() + 1).orElse(1);
        CompensationCalculation saved = calculations.save(new CompensationCalculation(application, employeeId, nextVersionNo,
                incident.getVersion(), eligibleAmount, allocatedRefundTotal, baseAmount, request.rate(), compensationAmount,
                toJson(latest), toJson(accountResponses), "배상비율 " + request.rate() + "% 적용 계산", POLICY_VERSION));

        return new CalculateCompensationResponse(saved.getId(), saved.getVersionNo(), saved.getPolicyVersion(),
                eligibleAmount.longValueExact(), allocatedRefundTotal.longValueExact(), baseAmount.longValueExact(),
                saved.getRate(), compensationAmount.longValueExact(), accountResponses, incident.getVersion(), incident.getVersion());
    }

    private String accountKey(CompensationTargetTransaction tx) {
        return tx.getCounterpartyBank() + "/" + tx.getCounterpartyAccount();
    }

    private BigDecimal sum(List<CompensationTargetTransaction> txs) {
        return txs.stream().map(CompensationTargetTransaction::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 거래 범위 제외 항목이 해당(APPLIES)인 거래를 뺀다. 사건 전체 제외는 호출하는 쪽에서 target을 0으로 둔다. */
    private List<CompensationTargetTransaction> targetTxs(List<CompensationTargetTransaction> txs,
            Map<String, CompJudgeService.Status> latest) {
        return txs.stream().filter(tx -> CheckItems.ALL.stream()
                .filter(item -> item.kind() == CheckItem.Kind.EXCLUSION && item.scope() == CheckItem.Scope.TX)
                .noneMatch(item -> latest.get(item.code() + "-" + tx.getIncidentTransactionId()) == CompJudgeService.Status.APPLIES))
                .toList();
    }

    private Map<String, CompJudgeService.Status> latestResults(long incidentId) {
        Map<String, CompJudgeService.Status> result = new LinkedHashMap<>();
        history.latestByTarget(incidentId, REVIEW_TYPE)
                .forEach((targetId, entry) -> result.put(targetId,
                        CompJudgeService.Status.valueOf(entry.data().path("employeeResult").stringValue())));
        return result;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not serialize compensation calculation data.", exception);
        }
    }
}
