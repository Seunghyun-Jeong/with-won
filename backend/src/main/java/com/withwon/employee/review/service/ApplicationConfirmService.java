package com.withwon.employee.review.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.review.controller.ConfirmApplicationRequest;
import com.withwon.employee.review.controller.ConfirmApplicationResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자율배상 신청서 검토 확정(EMP-15, 직원-29, 직원-40). 심사 결정(EMP-32)과 분리되어 있고, 고객이 낸 제출본 중
 * 가장 최근 것만 확정할 수 있다(중간에 보완으로 새 제출본이 생기면 예전 formVersionId는 더 확정할 수 없음).
 * 확정은 application_form_versions.version_type만 "CONFIRMED"로 바꾸고 form_data는 손대지 않으며,
 * 다른 EMP-09 검토와 같은 application_reviews 표에 이력을 남긴다(reviewType="FORM_CONFIRM").
 */
@Service
public class ApplicationConfirmService {

    private static final String REVIEW_TYPE_FORM_CONFIRM = "FORM_CONFIRM";
    private static final String STATUS_CONFIRMED = "CONFIRMED";

    private final ApplicationRepository applications;
    private final ApplicationFormVersionRepository formVersions;
    private final EmployeeIncidentAccessService access;
    private final ReviewHistory history;
    private final EntityManager em;

    public ApplicationConfirmService(ApplicationRepository applications, ApplicationFormVersionRepository formVersions,
            EmployeeIncidentAccessService access, ReviewHistory history, EntityManager em) {
        this.applications = applications;
        this.formVersions = formVersions;
        this.access = access;
        this.history = history;
        this.em = em;
    }

    @Transactional
    public ConfirmApplicationResponse confirm(Long employeeId, Long applicationId, ConfirmApplicationRequest request) {
        var application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        ApplicationFormVersion formVersion = formVersions.findByIdAndApplication_Id(request.formVersionId(), applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException(
                        "이 신청서의 제출본이 아닙니다: " + request.formVersionId()));
        ApplicationFormVersion latest = formVersions.findTopByApplication_IdOrderByVersionNoDesc(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("제출본이 없습니다: " + applicationId));
        if (!latest.getId().equals(formVersion.getId())) {
            throw new ReviewStateConflictException("가장 최근 제출본만 확정할 수 있습니다: " + request.formVersionId());
        }

        Long incidentId = incident.getId();
        String targetId = String.valueOf(applicationId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("formVersionId", formVersion.getId());
        history.record(incidentId, employeeId, REVIEW_TYPE_FORM_CONFIRM, STATUS_CONFIRMED, request.reason(), targetId,
                data, history.latest(incidentId, REVIEW_TYPE_FORM_CONFIRM, targetId));
        formVersion.confirm();

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new ConfirmApplicationResponse(formVersion.getId(), STATUS_CONFIRMED, incident.getVersion());
    }
}
