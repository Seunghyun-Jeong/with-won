package com.withwon.employee.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.report.controller.PatchReportRequest;
import com.withwon.employee.report.controller.PatchReportResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 심사 보고서 수정(EMP-34, 직원-41/45). REPORT 유형 application_reviews 행을 고치는 게 아니라 previous_review_id로 이전 행을
 * 가리키는 새 행을 더해 이전 버전과 감사 이력을 보존한다(직원-19 타임라인, EMP-09와 같은 insert-only 체인 패턴).
 */
@Service
public class ReportEditService {

    private static final String REVIEW_TYPE_REPORT = "REPORT";

    private final ApplicationReviewRepository reviews;
    private final EmployeeIncidentAccessService access;
    private final AuditLogRepository auditLogs;
    private final ObjectMapper objectMapper;
    private final EntityManager em;

    public ReportEditService(ApplicationReviewRepository reviews, EmployeeIncidentAccessService access,
            AuditLogRepository auditLogs, ObjectMapper objectMapper, EntityManager em) {
        this.reviews = reviews;
        this.access = access;
        this.auditLogs = auditLogs;
        this.objectMapper = objectMapper;
        this.em = em;
    }

    @Transactional
    public PatchReportResponse update(Long employeeId, Long reportId, PatchReportRequest request) {
        ApplicationReview report = reviews.findById(reportId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("보고서를 찾을 수 없습니다: " + reportId));
        if (!REVIEW_TYPE_REPORT.equals(report.getReviewType())) {
            throw new ReviewTargetNotFoundException("보고서가 아닙니다: " + reportId);
        }
        if (reviews.existsByPreviousReviewId(reportId)) {
            throw new ReviewStateConflictException("현재 보고서 버전이 아닙니다(더 새 버전이 있습니다): " + reportId);
        }

        Incident incident = access.getAssignedIncident(employeeId, report.getIncidentId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        ApplicationReview updated = reviews.save(new ApplicationReview(report.getIncidentId(), employeeId,
                REVIEW_TYPE_REPORT, report.getStatus(), toJson(request.sections()), request.reason(),
                report.getConfirmedAt(), reportId, report.getVersionNo() + 1));

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        auditLogs.save(AuditLog.of(report.getIncidentId(), employeeId, "UPDATE", "REPORT", updated.getId()));
        return new PatchReportResponse(updated.getId(), updated.getVersionNo(), LocalDateTime.now(), incident.getVersion());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not serialize report sections.", exception);
        }
    }
}
