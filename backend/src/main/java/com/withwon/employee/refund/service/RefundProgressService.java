package com.withwon.employee.refund.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.result.controller.ApplicationProgressResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 금감원 제출 이후 환급 절차의 외부 응답 단계. 직원은 영업점 지급 통지만 하고, 금감원 환급 결정과 영업점 지급 완료 결과는
 * 외부 기관이 보내는 결과라 RefundExternalResponseMock이 일정 시간 뒤 advanceDue로 대신 받는다. 결과 수신 후 절차 종료는 담당자가 확인한다.
 * 영업점 지급 완료를 받을 때 환급 합계를 고객 계좌에 입금한다.
 */
@Service
public class RefundProgressService {

    private static final Logger log = LoggerFactory.getLogger(RefundProgressService.class);
    // 금감원 환급 결정(모의)이 통지하는 환급 비율. 계좌별 확정 피해액의 30%로 고정한다.
    static final int REFUND_RATE_PERCENT = 30;

    private final EmployeeIncidentAccessService access;
    private final ApplicationRepository applications;
    private final StatusHistoryRepository histories;
    private final TransactionTemplate transactions;
    private final EntityManager em;
    private final RefundResultRecordRepository refundResults;
    private final TransactionRepository bankTransactions;
    private final AccountRepository accounts;

    public RefundProgressService(EmployeeIncidentAccessService access, ApplicationRepository applications,
            StatusHistoryRepository histories, TransactionTemplate transactions, EntityManager em,
            RefundResultRecordRepository refundResults, TransactionRepository bankTransactions,
            AccountRepository accounts) {
        this.access = access;
        this.applications = applications;
        this.histories = histories;
        this.transactions = transactions;
        this.em = em;
        this.refundResults = refundResults;
        this.bankTransactions = bankTransactions;
        this.accounts = accounts;
    }

    @Transactional
    public ApplicationProgressResponse notifyBranch(Long employeeId, Long incidentId, Long version) {
        Incident incident = access.getAssignedIncident(employeeId, incidentId);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(version)) throw new IncidentVersionConflictException();
        Application refund = applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(application -> "REFUND".equals(application.getApplicationType()))
                .findFirst().orElseThrow(() -> new ReviewTargetNotFoundException("환급 신청이 없습니다."));
        refund.notifyBranchPayment();
        if (histories.existsByApplicationIdAndEventType(refund.getId(), "REFUND_BRANCH_NOTICE")) {
            throw new ReviewStateConflictException("이미 영업점에 지급을 통지했습니다.");
        }
        histories.save(StatusHistory.forRefundBranchNotice(incident, refund.getId(), em.getReference(Employee.class, employeeId)));
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new ApplicationProgressResponse(refund.getStatus(), incident.getStatus(), null, incident.getVersion());
    }

    /** 응답 시간이 지난 건을 다음 단계로 넘긴다. 한 건이 실패해도 나머지는 계속 처리한다. */
    public void advanceDue(long delaySeconds) {
        applications.findRefundsMissingDecisionAmounts().forEach(this::backfillMissingRefundAmounts);
        applications.findRefundsDueForFssDecision(delaySeconds)
                .forEach(id -> advance(id, "FSS_SUBMITTED", application -> {
                    application.receiveFssRefundDecision();
                    recordDecidedRefundAmountsForAssignee(application.getIncident());
                }));
        applications.findRefundsDueForBranchPayment(delaySeconds)
                .forEach(id -> advance(id, "REFUND_CONFIRMED", application -> {
                    // 입금이 실패하면 상태도 그대로 남도록 상태 변경보다 먼저 한다.
                    depositRefund(application);
                    application.receiveBranchPayment();
                }));
    }

    /** 계좌별 환급액 합계를 고객 계좌에 입금한다. 이미 입금했거나 합계가 0원이면 하지 않는다. */
    private void depositRefund(Application refund) {
        if (bankTransactions.existsByApplicationId(refund.getId())) return;
        Incident incident = refund.getIncident();
        BigDecimal total = refundResults.findAllByIncident_IdOrderByVersionNoDesc(incident.getId()).stream()
                .map(RefundResultRecord::getRefundAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) return;
        Account account = accounts.findFirstByCustomer_IdAndActiveTrueOrderByIdAsc(incident.getCustomer().getId())
                .orElseThrow(() -> new ReviewStateConflictException("고객의 입금 가능한 활성 계좌가 없습니다."));
        em.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        if (!account.isActive()) throw new ReviewStateConflictException("지급 계좌가 비활성 상태입니다.");
        bankTransactions.save(BankTransaction.refundPayout(account, refund.getId(), total, LocalDateTime.now()));
        account.credit(total);
        accounts.save(account);
    }

    /**
     * 금감원 환급 결정 통지에 담긴 사기이용계좌별 환급액을 저장한다. 자율배상 계산은 이 금액을 피해액에서 빼므로
     * 직원이 따로 입력하지 않아도 결정 수신과 함께 채워지게 한다. 아직 금감원 연동이 없어 모의 금액은
     * 계좌별 확정 피해액의 REFUND_RATE_PERCENT(30%, 원 미만 버림)다. 연동이 붙으면 통지에 온 금액으로 바꾸면 된다.
     * refund_result_records.employee_id가 필수라 기록자는 사건 담당 직원으로 둔다.
     */
    private void recordDecidedRefundAmountsForAssignee(Incident incident) {
        Employee assignee = incident.getAssignedEmployee();
        if (assignee == null) {
            log.warn("담당 직원이 없어 금감원 결정 환급액(모의)을 저장하지 못했습니다: incidentId={}", incident.getId());
            return;
        }
        recordMockRefundAmounts(incident, assignee.getId());
    }

    /** 금융감독원 제출 시 확정 피해 거래를 계좌별로 합산해 30% 모의 환급금을 즉시 저장한다. */
    public void recordMockRefundAmounts(Incident incident, Long employeeId) {
        Map<String, OutgoingTransactionProjection> accountOf = new LinkedHashMap<>();
        Map<String, BigDecimal> damageOf = new LinkedHashMap<>();
        for (OutgoingTransactionProjection tx : bankTransactions.findConfirmed(incident.getId())) {
            String key = tx.getCounterpartyBank() + "/" + tx.getCounterpartyAccount();
            accountOf.putIfAbsent(key, tx);
            damageOf.merge(key, tx.getAmount(), BigDecimal::add);
        }
        LocalDate noticeDate = LocalDate.now();
        damageOf.forEach((key, damage) -> {
            OutgoingTransactionProjection account = accountOf.get(key);
            BigDecimal refund = damage.multiply(BigDecimal.valueOf(REFUND_RATE_PERCENT)).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
            refundResults.findByIncident_IdAndFraudBankCodeAndFraudAccountNumber(
                            incident.getId(), account.getCounterpartyBank(), account.getCounterpartyAccount())
                    .ifPresentOrElse(existing -> existing.update(employeeId, refund, noticeDate),
                            () -> refundResults.save(new RefundResultRecord(incident, employeeId,
                                    account.getCounterpartyBank(), account.getCounterpartyAccount(), refund, noticeDate)));
        });
    }

    /** 제출 즉시 저장 로직이 생기기 전에 결정 수신 상태로 넘어간 기존 사건의 누락 금액을 보정한다. */
    private void backfillMissingRefundAmounts(Long applicationId) {
        try {
            transactions.executeWithoutResult(status -> {
                Application application = applications.findById(applicationId).orElse(null);
                if (application == null) return;
                Incident incident = application.getIncident();
                em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
                em.refresh(application);
                if (!"REFUND_CONFIRMED".equals(application.getStatus())
                        && !"BRANCH_PAID".equals(application.getStatus())
                        && !"REFUNDED".equals(application.getStatus())) return;
                recordDecidedRefundAmountsForAssignee(incident);
            });
        } catch (RuntimeException exception) {
            log.warn("누락된 금융감독원 환급액(모의) 보정 실패: applicationId={}", applicationId, exception);
        }
    }

    private void advance(Long applicationId, String expected, Consumer<Application> transition) {
        try {
            transactions.executeWithoutResult(status -> {
                Application application = applications.findById(applicationId).orElse(null);
                if (application == null) return;
                // 직원 작업과 같은 사건 잠금을 잡아 순서를 맞춘다. 파드가 여럿이어도 먼저 잡은 쪽만 넘기고 나머지는 아래에서 건너뛴다.
                Incident incident = application.getIncident();
                em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
                em.refresh(application);
                if (!expected.equals(application.getStatus())) return;
                transition.accept(application);
                histories.save(StatusHistory.forApplication(incident, applicationId, null, expected, application.getStatus()));
                // 외부 응답은 사건을 종료하지 않는다. 지급 결과를 본 담당자의 종료 확인이 마지막 상태를 바꾼다.
            });
        } catch (RuntimeException exception) {
            log.warn("환급 외부 응답(모의) 처리 실패: applicationId={}, from={}", applicationId, expected, exception);
        }
    }
}
