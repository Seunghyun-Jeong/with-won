package com.withwon.employee.refund.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistory;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.employee.result.controller.ApplicationProgressResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 금감원 제출 이후 환급 절차의 외부 응답 단계. 직원은 영업점 지급 통지만 하고, 금감원 환급 결정과 영업점 지급 완료 결과는
 * 외부 기관이 보내는 결과라 RefundExternalResponseMock이 일정 시간 뒤 advanceDue로 대신 받는다. 결과 수신 후 절차 종료는 담당자가 확인한다.
 */
@Service
public class RefundProgressService {

    private static final Logger log = LoggerFactory.getLogger(RefundProgressService.class);

    private final EmployeeIncidentAccessService access;
    private final ApplicationRepository applications;
    private final StatusHistoryRepository histories;
    private final TransactionTemplate transactions;
    private final EntityManager em;

    public RefundProgressService(EmployeeIncidentAccessService access, ApplicationRepository applications,
            StatusHistoryRepository histories, TransactionTemplate transactions, EntityManager em) {
        this.access = access;
        this.applications = applications;
        this.histories = histories;
        this.transactions = transactions;
        this.em = em;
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
        applications.findRefundsDueForFssDecision(delaySeconds)
                .forEach(id -> advance(id, "FSS_SUBMITTED", Application::receiveFssRefundDecision));
        applications.findRefundsDueForBranchPayment(delaySeconds)
                .forEach(id -> advance(id, "REFUND_CONFIRMED", Application::receiveBranchPayment));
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
