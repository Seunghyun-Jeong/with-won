package com.withwon.employee.review.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.employee.review.controller.AiChangePayload;
import com.withwon.employee.review.controller.ClassificationPayload;
import com.withwon.employee.review.controller.DiscrepancyPayload;
import com.withwon.employee.review.controller.ReviewActionRequest;
import com.withwon.employee.review.controller.ReviewActionResponse;
import com.withwon.employee.review.controller.TimelinePayload;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검토 저장(직원-19, 23, 26, 5, EMP-09)의 입구. reviewType마다 서비스가 따로 있고 여기서는 공통 순서만 맡는다:
 * 담당자 확인(없으면 404, 담당이 아니면 403) → 사건 행을 잠가(SELECT ... FOR UPDATE) 다시 읽기 → 요청 version이 사건 version과 다르면 409 → 종류별 처리 → 사건 version 올리기.
 * 같은 version으로 요청 둘이 동시에 들어오면 비교를 둘 다 통과해 두 번째가 낙관적 락 예외(500)를 받으므로, 비교 전에 잠가 둔다.
 * 두 번째 요청은 앞 요청이 끝날 때까지 기다렸다가 올라간 version을 읽고 409를 받는다.
 * 검토는 incidents 컬럼을 바꾸지 않으므로 version만 올린다. OPTIMISTIC_FORCE_INCREMENT는 커밋 때 올려 응답에 올린 뒤의 값을 줄 수 없어
 * PESSIMISTIC_FORCE_INCREMENT를 쓴다(바로 올린다).
 * 한 트랜잭션이라 종류별 처리가 실패하면 아무것도 저장되지 않는다.
 */
@Service
public class EmployeeReviewService {

    private final EmployeeIncidentAccessService access;
    private final EntityManager em;
    private final AiChangeReviewService aiChange;
    private final TimelineReviewService timeline;
    private final ClassificationReviewService classification;
    private final DiscrepancyReviewService discrepancy;

    public EmployeeReviewService(EmployeeIncidentAccessService access, EntityManager em, AiChangeReviewService aiChange,
            TimelineReviewService timeline, ClassificationReviewService classification, DiscrepancyReviewService discrepancy) {
        this.access = access;
        this.em = em;
        this.aiChange = aiChange;
        this.timeline = timeline;
        this.classification = classification;
        this.discrepancy = discrepancy;
    }

    @Transactional
    public ReviewActionResponse save(Long employeeId, Long incidentId, ReviewActionRequest request) {
        Incident incident = access.getAssignedIncident(employeeId, incidentId);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }
        // payload 종류는 요청 변환이 reviewType으로 골랐으므로 항상 reviewType과 맞다.
        ReviewResult result = switch (request.reviewType()) {
            case AI_CHANGE -> aiChange.review(employeeId, incidentId, request.action(), (AiChangePayload) request.payload(), request.reason());
            case TIMELINE -> timeline.review(employeeId, incidentId, request.action(), (TimelinePayload) request.payload(), request.reason());
            case CLASSIFICATION -> classification.review(employeeId, incidentId, request.action(),
                    (ClassificationPayload) request.payload(), request.reason());
            case DISCREPANCY -> discrepancy.review(employeeId, incidentId, request.action(), (DiscrepancyPayload) request.payload(), request.reason());
        };
        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new ReviewActionResponse(request.reviewType(), result.targetId(), result.reviewStatus(), incident.getVersion());
    }
}
