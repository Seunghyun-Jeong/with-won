package com.withwon.employee.result.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.result.controller.DecisionRequest;
import com.withwon.employee.result.controller.DecisionRevisionRequest;
import com.withwon.employee.result.controller.DecisionRevisionResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 심사 결과 정정(EMP-36, 직원-43). 기존 결과(decisions 행)는 그대로 두고 previous_decision_id로 그 행을 가리키는 새 행을
 * 더한다 — 결정을 새로 만드는 로직 자체는 EMP-32와 같아 DecisionService.apply를 그대로 쓴다. 모의 입금이
 * 이미 된 결정은 역분개 정책이 정해지기 전까지 정정을 막는다.
 */
@Service
public class DecisionRevisionService {

    private final ApplicationRepository applications;
    private final EmployeeIncidentAccessService access;
    private final DecisionRepository decisions;
    private final TransactionRepository transactions;
    private final DecisionService decisionService;
    private final EntityManager em;

    public DecisionRevisionService(ApplicationRepository applications, EmployeeIncidentAccessService access,
            DecisionRepository decisions, TransactionRepository transactions, DecisionService decisionService,
            EntityManager em) {
        this.applications = applications;
        this.access = access;
        this.decisions = decisions;
        this.transactions = transactions;
        this.decisionService = decisionService;
        this.em = em;
    }

    @Transactional
    public DecisionRevisionResponse revise(Long employeeId, Long applicationId, DecisionRevisionRequest request,
            String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        DecisionRequest revisedDecisionRequest = new DecisionRequest(request.revisedDecision().decisionType(),
                request.revisedDecision().calculationId(), request.revisedDecision().reason(),
                request.revisedDecision().publicReason(), request.revisedDecision().evidenceReferences(), request.version());
        String requestHash = hashRequest(applicationId, request);

        var existing = decisions.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!requestHash.equals(existing.get().getRequestHash())) {
                throw new IdempotencyConflictException();
            }
            Decision decision = existing.get();
            Application application = decision.getApplication();
            return toResponse(decision, application);
        }

        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        Decision target = decisions.findById(request.decisionId())
                .orElseThrow(() -> new ReviewTargetNotFoundException("결정을 찾을 수 없습니다: " + request.decisionId()));
        if (!target.getApplication().getId().equals(applicationId)) {
            throw new ReviewRequestInvalidException("이 신청 절차의 결정이 아닙니다: " + request.decisionId());
        }
        if (transactions.existsByDecisionId(target.getId())) {
            throw new ReviewRequestInvalidException("모의 입금 이후 정정은 아직 지원하지 않습니다(역분개 정책 미정): " + request.decisionId());
        }

        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }
        var latest = decisions.findAllByApplication_IdOrderByVersionNoDesc(applicationId).stream().findFirst();
        if (latest.isEmpty() || !latest.get().getId().equals(target.getId())) {
            throw new ReviewStateConflictException("가장 최근 결정이 아닙니다: " + request.decisionId());
        }

        LocalDateTime now = LocalDateTime.now();
        application.prepareDecisionRevision();
        incident.reopen();
        DecisionService.Outcome outcome = decisionService.apply(employeeId, application, incident,
                revisedDecisionRequest, idempotencyKey, requestHash, now, target.getId());

        if (applications.findAllByIncident_IdOrderByIdAsc(incident.getId()).stream().allMatch(Application::isTerminal)) {
            incident.close(now);
        }

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return toResponse(outcome.decision(), application);
    }

    private DecisionRevisionResponse toResponse(Decision decision, Application application) {
        return new DecisionRevisionResponse(decision.getId(), decision.getVersionNo(), application.getStatus(),
                application.getIncident().getVersion());
    }

    private String hashRequest(Long applicationId, DecisionRevisionRequest request) {
        String value = applicationId + "\n" + request.decisionId() + "\n" + request.revisedDecision().decisionType() + "\n"
                + request.revisedDecision().calculationId() + "\n" + request.revisedDecision().reason() + "\n"
                + request.revisedDecision().publicReason() + "\n" + request.revisedDecision().evidenceReferences() + "\n"
                + request.reason() + "\n" + request.version();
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
