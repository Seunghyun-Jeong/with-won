package com.withwon.employee.refund.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.refund.controller.RefundResultItem;
import com.withwon.employee.refund.controller.RegisterRefundResultsRequest;
import com.withwon.employee.refund.controller.RegisterRefundResultsResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사기 계좌별 모의 환급 결과 등록(EMP-27, 직원-37). 전달된 계좌만 upsert하고 미전달 계좌는 그대로 둔다("부분 등록").
 * "필요한 계좌"는 이 사건에서 확정된(CONFIRMED) 출금 거래들의 받는 계좌(counterparty) 집합이다 — 환급·자율배상 양쪽이 같은 집합을 본다("동시 신청에 적용").
 * 계좌별 피해액(확정 거래 합)을 넘는 환급액은 막는다. 환급 신청 절차가 반려·철회로 끝났으면 입력값과 상관없이 0으로 등록한다(직원-37).
 * 모든 계좌의 결과가 등록되면 환급 신청을 REFUND_CONFIRMED로 바꾼다.
 */
@Service
public class RefundResultService {

    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";
    private static final String APPLICATION_TYPE_REFUND = "REFUND";

    private final EmployeeIncidentAccessService access;
    private final TransactionRepository transactions;
    private final RefundResultRecordRepository refundResults;
    private final ApplicationRepository applications;
    private final RefundCompletionService refundCompletion;
    private final EntityManager em;

    public RefundResultService(EmployeeIncidentAccessService access, TransactionRepository transactions,
            RefundResultRecordRepository refundResults, ApplicationRepository applications,
            RefundCompletionService refundCompletion, EntityManager em) {
        this.access = access;
        this.transactions = transactions;
        this.refundResults = refundResults;
        this.applications = applications;
        this.refundCompletion = refundCompletion;
        this.em = em;
    }

    @Transactional
    public RegisterRefundResultsResponse register(Long employeeId, Long incidentId, RegisterRefundResultsRequest request) {
        Incident incident = access.getAssignedIncident(employeeId, incidentId);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }
        if ("CLOSED".equals(incident.getStatus())) {
            throw new ReviewStateConflictException("종결된 사건의 환급 결과는 변경할 수 없습니다.");
        }
        List<Application> incidentApplications = applications.findAllByIncident_IdOrderByIdAsc(incidentId);
        Application refundApplication = incidentApplications.stream()
                .filter(application -> APPLICATION_TYPE_REFUND.equals(application.getApplicationType()))
                .findFirst().orElse(null);
        if (refundApplication != null && "REFUNDED".equals(refundApplication.getStatus())) {
            throw new ReviewStateConflictException("환급 완료 후에는 환급 결과를 변경할 수 없습니다.");
        }
        if (refundApplication != null && !List.of("FSS_SUBMITTED", "REFUND_CONFIRMED", "REJECTED", "WITHDRAWN")
                .contains(refundApplication.getStatus())) {
            throw new ReviewStateConflictException("금감원 제출 이후에 환급 결과를 등록할 수 있습니다.");
        }
        if (incidentApplications.stream().anyMatch(application -> APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType())
                && List.of("APPROVED", "PAYOUT_PENDING", "COMPLETED").contains(application.getStatus()))) {
            throw new ReviewStateConflictException("배상 승인 이후에는 환급 결과를 변경할 수 없습니다.");
        }

        List<OutgoingTransactionProjection> confirmed = transactions.findConfirmed(incidentId);
        Map<String, BigDecimal> requiredByAccount = confirmed.stream().collect(java.util.stream.Collectors.groupingBy(
                this::accountKey, java.util.stream.Collectors.reducing(BigDecimal.ZERO, OutgoingTransactionProjection::getAmount, BigDecimal::add)));
        Map<String, String> bankCodeByAccount = confirmed.stream()
                .collect(java.util.stream.Collectors.toMap(this::accountKey, OutgoingTransactionProjection::getCounterpartyBank, (a, b) -> a));

        // 직원-37: 환급이 반려·철회로 끝나면 모든 계좌의 환급금을 0으로 본다. 직원이 입력한 금액과 상관없이 0으로 등록한다.
        boolean refundEnded = refundCompletion.isRefundRejectedOrWithdrawn(incidentId);
        for (RefundResultItem item : request.refundResults()) {
            String key = item.fraudBankCode() + "/" + item.fraudAccountNumber();
            BigDecimal damage = requiredByAccount.get(key);
            if (damage == null) {
                throw new ReviewRequestInvalidException(
                        "확정된 피해 거래의 수취 계좌가 아닙니다: " + item.fraudBankCode() + " " + item.fraudAccountNumber());
            }
            BigDecimal refundAmount = refundEnded ? BigDecimal.ZERO : item.refundAmount();
            if (refundAmount.compareTo(damage) > 0) {
                throw new ReviewRequestInvalidException(
                        "환급액이 그 계좌의 확정 피해액을 넘습니다: " + item.fraudAccountNumber());
            }

            var existing = refundResults.findByIncident_IdAndFraudBankCodeAndFraudAccountNumber(
                    incidentId, item.fraudBankCode(), item.fraudAccountNumber());
            if (existing.isPresent()) {
                existing.get().update(employeeId, refundAmount, item.noticeDate());
            } else {
                refundResults.save(new RefundResultRecord(
                        incident, employeeId, item.fraudBankCode(), item.fraudAccountNumber(), refundAmount, item.noticeDate()));
            }
        }

        int requiredCount = requiredByAccount.size();
        int registeredCount = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incidentId).size();
        // completed는 개수가 아니라 계좌 자체가 다 등록됐는지로 판단한다(RefundCompletionService). 개수만 보면 같은
        // 계좌를 중복 등록했을 때 다른 계좌가 빠져도 완료로 잘못 판정할 수 있다.
        boolean completed = refundCompletion.isCompleted(incidentId);
        if (completed && refundApplication != null
                && ("FSS_SUBMITTED".equals(refundApplication.getStatus())
                    || "REFUND_CONFIRMED".equals(refundApplication.getStatus()))) {
            boolean noRefund = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incidentId).stream()
                    .map(RefundResultRecord::getRefundAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).signum() == 0;
            refundApplication.confirmRefundAmount(LocalDateTime.now(), noRefund);
            if (noRefund && incidentApplications.stream().allMatch(Application::isTerminal)) {
                incident.close(LocalDateTime.now());
            }
        }
        String compensationStatus = incidentApplications.stream()
                .filter(application -> APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType()))
                .map(Application::getStatus)
                .findFirst()
                .orElse(null);

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new RegisterRefundResultsResponse(registeredCount, requiredCount, completed, compensationStatus, incident.getVersion());
    }

    private String accountKey(OutgoingTransactionProjection projection) {
        return projection.getCounterpartyBank() + "/" + projection.getCounterpartyAccount();
    }
}
