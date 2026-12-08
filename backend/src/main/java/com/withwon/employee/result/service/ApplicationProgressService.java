package com.withwon.employee.result.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.result.controller.ApplicationProgressResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 신청 심사 결정 이후의 환급 확인과 자율배상 지급을 각각 독립된 상태 전이로 처리한다.
 * 자율배상은 환급과 같은 순서를 따른다: 직원의 영업점 지급 통지 → 영업점 지급 완료 수신(현재 모의 응답) → 직원의 절차 종료.
 */
@Service
public class ApplicationProgressService {

    static final String COMPENSATION_BRANCH_PAID = "COMPENSATION_BRANCH_PAID";
    private static final Logger log = LoggerFactory.getLogger(ApplicationProgressService.class);

    private final EmployeeIncidentAccessService access;
    private final ApplicationRepository applications;
    private final DecisionRepository decisions;
    private final TransactionRepository transactions;
    private final AccountRepository accounts;
    private final StatusHistoryRepository histories;
    private final TransactionTemplate transactionTemplate;
    private final EntityManager em;

    public ApplicationProgressService(EmployeeIncidentAccessService access, ApplicationRepository applications,
            DecisionRepository decisions, TransactionRepository transactions, AccountRepository accounts,
            StatusHistoryRepository histories, TransactionTemplate transactionTemplate, EntityManager em) {
        this.access = access;
        this.applications = applications;
        this.decisions = decisions;
        this.transactions = transactions;
        this.accounts = accounts;
        this.histories = histories;
        this.transactionTemplate = transactionTemplate;
        this.em = em;
    }

    @Transactional
    public ApplicationProgressResponse completeRefund(Long employeeId, Long incidentId, Long ignoredVersion) {
        Incident incident = access.getAssignedIncident(employeeId, incidentId);
        // 지급 결과 수신 후에는 배경 응답이 사건 version을 바꾼 수 있다. 종료 요청은 사건을 잠그고
        // BRANCH_PAID 상태를 다시 검증하므로, 화면에 남은 version을 이유로 담당자를 막지 않는다.
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        Application refund = applicationOf(incidentId, "REFUND");
        refund.completeRefund(LocalDateTime.now());
        closeIfAllTerminal(incident);
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return response(refund, incident, null);
    }

    /** 영업점 지급 통지. 통지 시각은 모의 응답이 지급 완료를 보낼 때를 재는 기준이라 이력으로 남긴다. */
    @Transactional
    public ApplicationProgressResponse queuePayout(Long employeeId, Long applicationId, Long version) {
        Application compensation = compensationOf(applicationId);
        Incident incident = access.getAssignedIncident(employeeId, compensation.getIncident().getId());
        lockAndCheckVersion(incident, version);
        latestApprovedDecision(applicationId);
        compensation.awaitCompensationPayout();
        histories.save(StatusHistory.forApplication(incident, applicationId, em.getReference(Employee.class, employeeId),
                "APPROVED", "PAYOUT_PENDING"));
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return response(compensation, incident, null);
    }

    /** 통지 뒤 delaySeconds가 지난 건의 영업점 지급 완료를 받는다(모의 응답). 한 건이 실패해도 나머지는 계속 처리한다. */
    public void receiveDuePayouts(long delaySeconds) {
        for (Long applicationId : applications.findCompensationsDueForBranchPayment(delaySeconds)) {
            try {
                transactionTemplate.executeWithoutResult(status -> receivePayout(applicationId));
            } catch (RuntimeException exception) {
                log.warn("자율배상 영업점 지급 완료(모의) 처리 실패: applicationId={}", applicationId, exception);
            }
        }
    }

    // 영업점이 지급을 마친 시점이라 고객 계좌 입금도 여기서 한다. 신청 상태는 담당자가 결과를 확인하고 종료할 때 바뀐다.
    private void receivePayout(Long applicationId) {
        Application compensation = applications.findById(applicationId).orElse(null);
        if (compensation == null) return;
        // 직원 작업과 같은 사건 잠금을 잡아 순서를 맞춘다. 파드가 여럿이어도 먼저 잡은 쪽만 처리하고 나머지는 아래에서 건너뛴다.
        Incident incident = compensation.getIncident();
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(compensation);
        if (!"PAYOUT_PENDING".equals(compensation.getStatus())
                || histories.existsByApplicationIdAndEventType(applicationId, COMPENSATION_BRANCH_PAID)) {
            return;
        }
        Decision decision = latestApprovedDecision(applicationId);
        if (!transactions.existsByDecisionId(decision.getId())) {
            deposit(decision);
        }
        histories.save(StatusHistory.forCompensationBranchPaid(incident, applicationId));
    }

    private void deposit(Decision decision) {
        Account account = decision.getPayoutAccount();
        BigDecimal amount = decision.getAmount();
        if (account == null || amount == null || amount.signum() < 0) {
            throw new ReviewRequestInvalidException("지급 계좌나 배상액이 올바르지 않습니다.");
        }
        em.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        if (!account.isActive()) {
            throw new ReviewStateConflictException("지급 계좌가 비활성 상태입니다.");
        }
        transactions.save(BankTransaction.compensationPayout(account, decision.getId(), amount, LocalDateTime.now()));
        account.credit(amount);
        accounts.save(account);
    }

    /** 절차 종료. 영업점 지급 완료 결과를 받은 뒤 담당자가 확인하고 끝낸다. */
    @Transactional
    public ApplicationProgressResponse completePayout(Long employeeId, Long applicationId, Long ignoredVersion) {
        Application compensation = compensationOf(applicationId);
        Incident incident = access.getAssignedIncident(employeeId, compensation.getIncident().getId());
        // 환급 종료와 같다: 화면을 연 뒤 배경 응답이 도착했을 수 있어 화면 version 대신 잠근 뒤의 상태로 검증한다.
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!"PAYOUT_PENDING".equals(compensation.getStatus())
                || !histories.existsByApplicationIdAndEventType(applicationId, COMPENSATION_BRANCH_PAID)) {
            throw new ReviewStateConflictException("영업점 지급 완료 결과를 받은 뒤에 절차를 종료할 수 있습니다.");
        }
        compensation.completeCompensation(LocalDateTime.now());
        closeIfAllTerminal(incident);
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return response(compensation, incident, null);
    }

    private Application applicationOf(Long incidentId, String type) {
        return applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(application -> type.equals(application.getApplicationType()))
                .findFirst().orElseThrow(() -> new ReviewTargetNotFoundException("신청 절차를 찾을 수 없습니다: " + type));
    }

    private Application compensationOf(Long applicationId) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청 절차를 찾을 수 없습니다: " + applicationId));
        if (!"COMPENSATION".equals(application.getApplicationType())) {
            throw new ReviewRequestInvalidException("자율배상 신청 절차가 아닙니다: " + applicationId);
        }
        return application;
    }

    private Decision latestApprovedDecision(Long applicationId) {
        List<Decision> history = decisions.findAllByApplication_IdOrderByVersionNoDesc(applicationId);
        if (history.isEmpty() || !Decision.TYPE_APPROVE.equals(history.getFirst().getDecisionType())) {
            throw new ReviewStateConflictException("최신 배상 승인 결정이 없습니다.");
        }
        return history.getFirst();
    }

    private void lockAndCheckVersion(Incident incident, Long version) {
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(version)) throw new IncidentVersionConflictException();
    }

    private void closeIfAllTerminal(Incident incident) {
        if (applications.findAllByIncident_IdOrderByIdAsc(incident.getId()).stream().allMatch(Application::isTerminal)) {
            incident.close(LocalDateTime.now());
        }
    }

    private ApplicationProgressResponse response(Application application, Incident incident, Long depositTransactionId) {
        return new ApplicationProgressResponse(application.getStatus(), incident.getStatus(), depositTransactionId,
                incident.getVersion());
    }
}
