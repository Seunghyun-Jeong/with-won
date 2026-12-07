package com.withwon.employee.result.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 신청 심사 결정 이후의 환급 확인과 자율배상 모의 지급을 각각 독립된 상태 전이로 처리한다. */
@Service
public class ApplicationProgressService {

    private final EmployeeIncidentAccessService access;
    private final ApplicationRepository applications;
    private final DecisionRepository decisions;
    private final TransactionRepository transactions;
    private final AccountRepository accounts;
    private final EntityManager em;

    public ApplicationProgressService(EmployeeIncidentAccessService access, ApplicationRepository applications,
            DecisionRepository decisions, TransactionRepository transactions, AccountRepository accounts, EntityManager em) {
        this.access = access;
        this.applications = applications;
        this.decisions = decisions;
        this.transactions = transactions;
        this.accounts = accounts;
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

    @Transactional
    public ApplicationProgressResponse queuePayout(Long employeeId, Long applicationId, Long version) {
        Application compensation = compensationOf(applicationId);
        Incident incident = access.getAssignedIncident(employeeId, compensation.getIncident().getId());
        lockAndCheckVersion(incident, version);
        latestApprovedDecision(applicationId);
        compensation.awaitCompensationPayout();
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return response(compensation, incident, null);
    }

    @Transactional
    public ApplicationProgressResponse completePayout(Long employeeId, Long applicationId, Long version) {
        Application compensation = compensationOf(applicationId);
        Incident incident = access.getAssignedIncident(employeeId, compensation.getIncident().getId());
        lockAndCheckVersion(incident, version);
        if (!"PAYOUT_PENDING".equals(compensation.getStatus())) {
            throw new ReviewStateConflictException("배상 대기 상태에서만 지급할 수 있습니다.");
        }
        Decision decision = latestApprovedDecision(applicationId);
        if (transactions.existsByDecisionId(decision.getId())) {
            throw new ReviewStateConflictException("이미 지급한 결정입니다.");
        }
        Account account = decision.getPayoutAccount();
        BigDecimal amount = decision.getAmount();
        if (account == null || amount == null || amount.signum() < 0) {
            throw new ReviewRequestInvalidException("지급 계좌나 배상액이 올바르지 않습니다.");
        }
        em.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        if (!account.isActive()) {
            throw new ReviewStateConflictException("지급 계좌가 비활성 상태입니다.");
        }
        LocalDateTime now = LocalDateTime.now();
        BankTransaction deposit = transactions.save(BankTransaction.compensationPayout(account, decision.getId(), amount, now));
        account.credit(amount);
        accounts.save(account);
        compensation.completeCompensation(now);
        closeIfAllTerminal(incident);
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return response(compensation, incident, deposit.getId());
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
