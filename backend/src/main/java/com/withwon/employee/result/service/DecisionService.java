package com.withwon.employee.result.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.account.Account;
import com.withwon.domain.account.AccountRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.compensation.CompensationCalculationRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.notification.Notification;
import com.withwon.domain.notification.NotificationRepository;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.result.controller.DecisionRequest;
import com.withwon.employee.result.controller.DecisionResponse;
import com.withwon.employee.refund.service.RefundProgressService;
import com.withwon.integration.ai.service.EvidenceRefService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 절차별 심사 결정(EMP-32, 직원-34/37/39/40/42). 환급은 SUBMIT_TO_FSS/REJECT, 자율배상은 APPROVE/REJECT이고
 * 유형별 검증이 달라 서비스 안에서 분기한다. 자율배상 승인은 결정만 저장하고, 모의 입금은 별도의 지급 단계에서 처리한다.
 * payoutAccountId는 계좌 선택 화면이 없어 고객의 활성 계좌 중 가장 먼저 만든 것으로 서버가 정한다(임시 정책).
 */
@Service
public class DecisionService {

    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";

    /** depositTransactionId는 자율배상 승인에만 있다. */
    record Outcome(Decision decision, Long depositTransactionId) {
    }

    private final ApplicationRepository applications;
    private final EmployeeIncidentAccessService access;
    private final DecisionRepository decisions;
    private final CompensationCalculationRepository calculations;
    private final TransactionRepository transactions;
    private final AccountRepository accounts;
    private final NotificationRepository notifications;
    private final RefundCompletionService refundCompletion;
    private final RefundProgressService refundProgress;
    private final AuditLogRepository auditLogs;
    private final EvidenceRefService evidenceRefs;
    private final ObjectMapper objectMapper;
    private final EntityManager em;

    public DecisionService(ApplicationRepository applications, EmployeeIncidentAccessService access,
            DecisionRepository decisions, CompensationCalculationRepository calculations,
            TransactionRepository transactions, AccountRepository accounts, NotificationRepository notifications,
            RefundCompletionService refundCompletion, RefundProgressService refundProgress,
            AuditLogRepository auditLogs, EvidenceRefService evidenceRefs,
            ObjectMapper objectMapper, EntityManager em) {
        this.applications = applications;
        this.access = access;
        this.decisions = decisions;
        this.calculations = calculations;
        this.transactions = transactions;
        this.accounts = accounts;
        this.notifications = notifications;
        this.refundCompletion = refundCompletion;
        this.refundProgress = refundProgress;
        this.auditLogs = auditLogs;
        this.evidenceRefs = evidenceRefs;
        this.objectMapper = objectMapper;
        this.em = em;
    }

    @Transactional
    public DecisionResponse decide(Long employeeId, Long applicationId, DecisionRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        String requestHash = hashRequest(applicationId, request);
        var existing = decisions.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!requestHash.equals(existing.get().getRequestHash())) {
                throw new IdempotencyConflictException();
            }
            Decision decision = existing.get();
            return toResponse(decision, decision.getApplication(), decision.getApplication().getIncident(), null);
        }

        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        // 환급 금감원 제출은 현재 신청 상태를 잠근 뒤 최신 확정 거래를 기준으로 처리한다. 사건의 다른 영역이
        // version을 올렸다는 이유만으로 제출이 계속 409가 되지 않게 하고, 다른 결정은 기존 충돌 검사를 유지한다.
        boolean currentRefundSubmission = "REFUND".equals(application.getApplicationType())
                && Decision.TYPE_SUBMIT_TO_FSS.equals(request.decisionType())
                && "REVIEW".equals(application.getStatus());
        if (!incident.getVersion().equals(request.version()) && !currentRefundSubmission) {
            throw new IncidentVersionConflictException();
        }

        LocalDateTime now = LocalDateTime.now();
        Outcome outcome = apply(employeeId, application, incident, request, idempotencyKey, requestHash, now, null);

        boolean allTerminal = applications.findAllByIncident_IdOrderByIdAsc(incident.getId()).stream()
                .allMatch(Application::isTerminal);
        if (allTerminal) {
            incident.close(now);
        }

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        auditLogs.save(AuditLog.of(incident.getId(), employeeId, "DECIDE", "APPLICATION", application.getId()));
        return toResponse(outcome.decision(), application, incident, outcome.depositTransactionId());
    }

    /** previousDecisionId가 있으면 정정(EMP-36)이다. 결정을 새로 만드는 로직은 최초 결정과 정정이 같다. */
    Outcome apply(Long employeeId, Application application, Incident incident, DecisionRequest request,
            String idempotencyKey, String requestHash, LocalDateTime now, Long previousDecisionId) {
        return APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType())
                ? decideCompensation(employeeId, application, incident, request, idempotencyKey, requestHash, now, previousDecisionId)
                : decideRefund(employeeId, application, incident, request, idempotencyKey, requestHash, now, previousDecisionId);
    }

    private Outcome decideRefund(Long employeeId, Application application, Incident incident, DecisionRequest request,
            String idempotencyKey, String requestHash, LocalDateTime now, Long previousDecisionId) {
        String type = request.decisionType();
        if (Decision.TYPE_SUBMIT_TO_FSS.equals(type)) {
            application.submitToFss();
            // 현재는 외부 연동 대신 확정 피해액의 30%를 금융감독원 모의 환급금으로 즉시 저장한다.
            refundProgress.recordMockRefundAmounts(incident, employeeId);
        } else if (Decision.TYPE_REJECT.equals(type)) {
            application.reject(now);
        } else {
            throw new ReviewRequestInvalidException("환급 신청 절차의 decisionType이 올바르지 않습니다: " + type);
        }
        applications.save(application);
        Decision decision = saveDecision(employeeId, application, incident, request, idempotencyKey, requestHash, now,
                type, null, null, null, previousDecisionId);
        return new Outcome(decision, null);
    }

    private Outcome decideCompensation(Long employeeId, Application application, Incident incident, DecisionRequest request,
            String idempotencyKey, String requestHash, LocalDateTime now, Long previousDecisionId) {
        String type = request.decisionType();
        if (Decision.TYPE_REJECT.equals(type)) {
            application.reject(now);
            applications.save(application);
            Decision decision = saveDecision(employeeId, application, incident, request, idempotencyKey, requestHash, now,
                    type, null, null, null, previousDecisionId);
            return new Outcome(decision, null);
        }
        if (!Decision.TYPE_APPROVE.equals(type)) {
            throw new ReviewRequestInvalidException("자율배상 신청 절차의 decisionType이 올바르지 않습니다: " + type);
        }

        if (request.calculationId() == null) {
            throw new ReviewRequestInvalidException("자율배상 승인에는 calculationId가 필요합니다.");
        }
        CompensationCalculation calculation = calculations.findById(request.calculationId())
                .orElseThrow(() -> new ReviewTargetNotFoundException("산정 결과를 찾을 수 없습니다: " + request.calculationId()));
        var latest = calculations.findTopByApplication_IdOrderByVersionNoDesc(application.getId());
        if (latest.isEmpty() || !latest.get().getId().equals(calculation.getId())) {
            throw new ReviewRequestInvalidException("가장 최근 산정 결과가 아닙니다: " + request.calculationId());
        }
        if (calculation.getSourceIncidentVersion() != incident.getVersion()) {
            throw new IncidentVersionConflictException();
        }
        // 0원 배상 정책(EMP-32 비고): 배상액이 0원이면 입금 거래를 만들 금액 자체가 없어 모의 원장의
        // ck_transactions_amount(amount > 0) 제약을 만족할 수 없다. 승인 대신 반려로 처리하게 막는다.
        if (calculation.getCompensationAmount().signum() <= 0) {
            throw new ReviewRequestInvalidException("배상액이 0원이면 배상 승인을 할 수 없습니다. 배상 반려로 처리해 주세요.");
        }
        // 계좌별 환급액 자료가 확인되기 전에는 자율배상을 승인할 수 없다. 배상 대상 거래가 아예 없으면 EMP-31 계산과
        // 같은 이유로 이 검사를 건너뛴다 — "대상 거래 없는 사건"은 애초에 뗄 환급금도 없다.
        boolean hasTargets = !transactions.findConfirmedCompensationTargets(incident.getId()).isEmpty();
        if (hasTargets && !refundCompletion.isSatisfied(incident.getId())) {
            throw new ReviewRequestInvalidException("계좌별 환급액 자료가 확인되지 않아 자율배상을 승인할 수 없습니다.");
        }

        Account account = accounts.findFirstByCustomer_IdAndActiveTrueOrderByIdAsc(incident.getCustomer().getId())
                .orElseThrow(() -> new ReviewRequestInvalidException("고객의 입금 가능한 활성 계좌가 없습니다."));

        application.approveCompensation();
        applications.save(application);
        Decision decision = saveDecision(employeeId, application, incident, request, idempotencyKey, requestHash, now,
                type, calculation, calculation.getCompensationAmount(), account, previousDecisionId);

        notifications.save(new Notification(incident.getCustomer().getId(), incident, application.getId(),
                "COMPENSATION_DECISION", "자율배상 결정 안내", request.publicReason(), "COMPENSATION_DECISION:" + decision.getId()));

        return new Outcome(decision, null);
    }

    private Decision saveDecision(Long employeeId, Application application, Incident incident, DecisionRequest request,
            String idempotencyKey, String requestHash, LocalDateTime now, String type, CompensationCalculation calculation,
            java.math.BigDecimal amount, Account payoutAccount, Long previousDecisionId) {
        int nextVersionNo = decisions.findAllByApplication_IdOrderByVersionNoDesc(application.getId()).stream()
                .findFirst().map(d -> d.getVersionNo() + 1).orElse(1);
        String internalEvidence = toJson(evidenceRefs.confirm(incident.getId(), request.evidenceReferences()));
        return decisions.save(new Decision(application, employeeId, calculation, previousDecisionId, nextVersionNo, type,
                request.reason(), internalEvidence, request.publicReason(), amount, now, idempotencyKey, requestHash,
                payoutAccount));
    }

    DecisionResponse toResponse(Decision decision, Application application, Incident incident, Long depositTransactionId) {
        return new DecisionResponse(decision.getId(), application.getStatus(),
                decision.getAmount() == null ? null : decision.getAmount().longValueExact(), depositTransactionId,
                incident.getStatus(), incident.getVersion());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not serialize decision evidence.", exception);
        }
    }

    private String hashRequest(Long applicationId, DecisionRequest request) {
        String value = applicationId + "\n" + request.decisionType() + "\n" + request.calculationId() + "\n"
                + request.reason() + "\n" + request.publicReason() + "\n" + request.evidenceReferences() + "\n"
                + request.version();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(String.format("%02x", item));
            }
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
