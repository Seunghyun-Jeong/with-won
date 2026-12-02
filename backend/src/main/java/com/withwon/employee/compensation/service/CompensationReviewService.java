package com.withwon.employee.compensation.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.transaction.CompensationTargetTransaction;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.controller.CompensationReviewRequest;
import com.withwon.employee.compensation.controller.CompensationReviewRequest.ItemInput;
import com.withwon.employee.compensation.controller.CompensationReviewResponse;
import com.withwon.employee.compensation.controller.UpdatedCheckItemResponse;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.service.EvidenceRefService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자율배상 점검 결과 저장(EMP-29, 직원-35, 36). 항목별 판정은 application_reviews(review_type COMPENSATION_CHECK)에
 * targetId = "{itemCode}" 또는 "{itemCode}-{incidentTransactionId}"로 쌓고, eligible/excludedDamageAmount는 쌓인 결과
 * 전체로 매번 다시 계산한다. complete=true의 상태 전이(직원-44)는 아직 구현 전이라 EMP-27과 같은 이유로 status를 그대로 돌려준다.
 */
@Service
public class CompensationReviewService {

    private static final String REVIEW_TYPE = "COMPENSATION_CHECK";
    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";

    private static final Map<String, CheckItem> BY_CODE = CheckItems.ALL.stream()
            .collect(Collectors.toMap(CheckItem::code, Function.identity()));

    private final ApplicationRepository applications;
    private final EmployeeIncidentAccessService access;
    private final ReviewHistory history;
    private final EvidenceRefService evidenceRefs;
    private final TransactionRepository transactions;
    private final RefundResultRecordRepository refundResults;
    private final EntityManager em;

    public CompensationReviewService(ApplicationRepository applications, EmployeeIncidentAccessService access,
            ReviewHistory history, EvidenceRefService evidenceRefs, TransactionRepository transactions,
            RefundResultRecordRepository refundResults, EntityManager em) {
        this.applications = applications;
        this.access = access;
        this.history = history;
        this.evidenceRefs = evidenceRefs;
        this.transactions = transactions;
        this.refundResults = refundResults;
        this.em = em;
    }

    @Transactional
    public CompensationReviewResponse review(Long employeeId, Long applicationId, CompensationReviewRequest request) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        if (!APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType())) {
            throw new ReviewRequestInvalidException("자율배상 신청 절차가 아닙니다: " + applicationId);
        }
        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        List<CompensationTargetTransaction> targets = transactions.findConfirmedCompensationTargets(incident.getId());
        Set<Long> targetIds = targets.stream().map(CompensationTargetTransaction::getIncidentTransactionId)
                .collect(Collectors.toSet());

        List<UpdatedCheckItemResponse> updated = new ArrayList<>();
        Map<String, CompJudgeService.Status> latest = latestResults(incident.getId());
        for (ItemInput itemInput : request.items()) {
            CheckItem item = BY_CODE.get(itemInput.itemCode());
            if (item == null) {
                throw new ReviewRequestInvalidException("점검 항목이 없습니다: " + itemInput.itemCode());
            }
            validateScope(item, itemInput.incidentTransactionId(), targetIds);
            CompJudgeService.Status result = parseStatus(itemInput.employeeResult());
            String targetId = targetId(item.code(), itemInput.incidentTransactionId());

            var previous = history.latest(incident.getId(), REVIEW_TYPE, targetId);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("itemCode", item.code());
            data.put("incidentTransactionId", itemInput.incidentTransactionId());
            data.put("employeeResult", result.name());
            data.put("evidence", evidenceRefs.confirm(incident.getId(), itemInput.evidenceReferences()));
            history.record(incident.getId(), employeeId, REVIEW_TYPE, result.name(), itemInput.reason(), targetId, data, previous);

            latest.put(targetId, result);
            updated.add(new UpdatedCheckItemResponse(item.code(), itemInput.incidentTransactionId(), result.name()));
        }

        if (request.complete()) {
            validateComplete(targetIds, latest);
        }

        Amounts amounts = eligibleAndExcluded(targets, latest);
        boolean refundResultsCompleted = refundResultsCompleted(incident.getId());

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new CompensationReviewResponse(updated, amounts.eligible(), amounts.excluded(), refundResultsCompleted,
                application.getStatus(), incident.getVersion());
    }

    private void validateScope(CheckItem item, Long incidentTransactionId, Set<Long> targetIds) {
        if (item.scope() == CheckItem.Scope.INCIDENT) {
            if (incidentTransactionId != null) {
                throw new ReviewRequestInvalidException(item.code() + "은 사건 범위 항목이라 incidentTransactionId를 보낼 수 없습니다.");
            }
            return;
        }
        if (incidentTransactionId == null || !targetIds.contains(incidentTransactionId)) {
            throw new ReviewRequestInvalidException("이 사건의 확정된 배상 대상 거래가 아닙니다: " + incidentTransactionId);
        }
    }

    private CompJudgeService.Status parseStatus(String value) {
        try {
            return CompJudgeService.Status.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new ReviewRequestInvalidException("employeeResult 값이 올바르지 않습니다: " + value);
        }
    }

    /** complete=true면 모든 항목 x 대상(사건 범위는 한 번, 거래 범위는 확정된 배상 대상 거래마다)에 결과가 있어야 한다. */
    private void validateComplete(Set<Long> targetIds, Map<String, CompJudgeService.Status> latest) {
        for (CheckItem item : CheckItems.ALL) {
            if (item.scope() == CheckItem.Scope.INCIDENT) {
                if (!latest.containsKey(targetId(item.code(), null))) {
                    throw new ReviewRequestInvalidException("예비심사 완료에는 모든 항목의 점검 결과가 필요합니다: " + item.code());
                }
                continue;
            }
            for (Long incidentTransactionId : targetIds) {
                if (!latest.containsKey(targetId(item.code(), incidentTransactionId))) {
                    throw new ReviewRequestInvalidException(
                            "예비심사 완료에는 모든 대상 거래의 점검 결과가 필요합니다: " + item.code() + "-" + incidentTransactionId);
                }
            }
        }
    }

    private record Amounts(long eligible, long excluded) {
    }

    /** 사건 범위 제외 항목이 해당이면 모든 대상 거래가 제외다. 그 외는 거래별 제외 항목이 해당인지로 가른다. */
    private Amounts eligibleAndExcluded(List<CompensationTargetTransaction> targets, Map<String, CompJudgeService.Status> latest) {
        boolean incidentExcluded = CheckItems.ALL.stream()
                .filter(item -> item.kind() == CheckItem.Kind.EXCLUSION && item.scope() == CheckItem.Scope.INCIDENT)
                .anyMatch(item -> latest.get(targetId(item.code(), null)) == CompJudgeService.Status.APPLIES);

        BigDecimal eligible = BigDecimal.ZERO;
        BigDecimal excluded = BigDecimal.ZERO;
        for (CompensationTargetTransaction tx : targets) {
            boolean txExcluded = incidentExcluded || CheckItems.ALL.stream()
                    .filter(item -> item.kind() == CheckItem.Kind.EXCLUSION && item.scope() == CheckItem.Scope.TX)
                    .anyMatch(item -> latest.get(targetId(item.code(), tx.getIncidentTransactionId())) == CompJudgeService.Status.APPLIES);
            if (txExcluded) {
                excluded = excluded.add(tx.getAmount());
            } else {
                eligible = eligible.add(tx.getAmount());
            }
        }
        return new Amounts(eligible.longValueExact(), excluded.longValueExact());
    }

    private Map<String, CompJudgeService.Status> latestResults(long incidentId) {
        Map<String, CompJudgeService.Status> result = new LinkedHashMap<>();
        history.latestByTarget(incidentId, REVIEW_TYPE)
                .forEach((targetId, entry) -> result.put(targetId,
                        CompJudgeService.Status.valueOf(entry.data().path("employeeResult").stringValue())));
        return result;
    }

    // EMP-27(RefundResultService)과 같은 계산: 확정된 출금 거래의 받는 계좌 집합이 "필요한 계좌"다.
    private boolean refundResultsCompleted(long incidentId) {
        List<OutgoingTransactionProjection> confirmed = transactions.findConfirmed(incidentId);
        long requiredCount = confirmed.stream()
                .map(tx -> tx.getCounterpartyBank() + "/" + tx.getCounterpartyAccount()).distinct().count();
        long registeredCount = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incidentId).size();
        return requiredCount > 0 && registeredCount >= requiredCount;
    }

    private static String targetId(String itemCode, Long incidentTransactionId) {
        return incidentTransactionId == null ? itemCode : itemCode + "-" + incidentTransactionId;
    }
}
