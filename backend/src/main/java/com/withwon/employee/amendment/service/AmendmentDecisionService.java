package com.withwon.employee.amendment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestAlreadyDecidedException;
import com.withwon.domain.amendment.AmendmentRequestNotFoundException;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.employee.amendment.controller.AmendmentApplicationResponse;
import com.withwon.employee.amendment.controller.AmendmentDecisionRequest;
import com.withwon.employee.amendment.controller.AmendmentDecisionResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 접수 후 변경 요청 승인·반려(EMP-25, 직원-33). "승인 시만 반영"하므로 반려는 상태만 바꾸고 신청서/신청 절차는 그대로 둔다.
 * 승인은 requestType에 따라 둘로 나뉜다: WITHDRAW는 연결된 신청 절차를 바로 종료하고(직원-34),
 * 그 외(CORRECT/ADD_TRANSACTION/REPLACE)는 changeData.changes를 최신 제출본에 덧씌운 새 AMENDED 버전을 만들어
 * 원본 제출본은 그대로 둔다("원본 보존, 변경 버전 관리").
 */
@Service
public class AmendmentDecisionService {

    private static final String STATUS_REQUESTED = "REQUESTED";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";
    private static final String REQUEST_TYPE_WITHDRAW = "WITHDRAW";

    public enum Decision {
        APPROVE, REJECT
    }

    private final AmendmentRequestRepository amendmentRequests;
    private final ApplicationRepository applications;
    private final ApplicationFormVersionRepository formVersions;
    private final EmployeeIncidentAccessService access;
    private final ObjectMapper objectMapper;
    private final EntityManager em;

    public AmendmentDecisionService(AmendmentRequestRepository amendmentRequests, ApplicationRepository applications,
            ApplicationFormVersionRepository formVersions, EmployeeIncidentAccessService access,
            ObjectMapper objectMapper, EntityManager em) {
        this.amendmentRequests = amendmentRequests;
        this.applications = applications;
        this.formVersions = formVersions;
        this.access = access;
        this.objectMapper = objectMapper;
        this.em = em;
    }

    @Transactional
    public AmendmentDecisionResponse decide(Long employeeId, Long requestId, AmendmentDecisionRequest request) {
        Decision decision = parseDecision(request.decisionType());

        AmendmentRequest amendmentRequest = amendmentRequests.findById(requestId)
                .orElseThrow(AmendmentRequestNotFoundException::new);
        Incident incident = access.getAssignedIncident(employeeId, amendmentRequest.getIncident().getId());
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }
        if (!STATUS_REQUESTED.equals(amendmentRequest.getStatus())) {
            throw new AmendmentRequestAlreadyDecidedException();
        }

        if (decision == Decision.APPROVE) {
            if (REQUEST_TYPE_WITHDRAW.equals(amendmentRequest.getRequestType())) {
                amendmentRequest.getApplications().forEach(Application::withdraw);
                if (applications.findAllByIncident_IdOrderByIdAsc(incident.getId()).stream()
                        .allMatch(Application::isTerminal)) {
                    incident.close(LocalDateTime.now());
                }
            } else {
                applyChanges(amendmentRequest);
            }
        }
        amendmentRequest.decide(decision == Decision.APPROVE ? STATUS_APPROVED : STATUS_REJECTED,
                request.reason(), LocalDateTime.now());

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        return new AmendmentDecisionResponse(amendmentRequest.getId(), amendmentRequest.getStatus(),
                amendmentRequest.getApplications().stream().map(AmendmentApplicationResponse::from).toList(),
                incident.getVersion());
    }

    private void applyChanges(AmendmentRequest amendmentRequest) {
        JsonNode changeData;
        try {
            changeData = objectMapper.readTree(amendmentRequest.getChangeData());
        } catch (Exception exception) {
            throw new IllegalStateException("Stored changeData is not valid JSON.", exception);
        }
        JsonNode changes = changeData.path("changes");
        if (!changes.isObject()) {
            throw new IllegalStateException("Stored changeData.changes must be a JSON object.");
        }
        for (Application application : amendmentRequest.getApplications()) {
            ApplicationFormVersion latest = formVersions.findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Application has no form version to amend: " + application.getId()));
            String mergedFormData = mergeFormData(latest.getFormData(), changes);
            ApplicationFormVersion amended = new ApplicationFormVersion(
                    application, latest.getVersionNo() + 1, "AMENDED", mergedFormData, latest.getSchemaVersion());
            formVersions.save(amended);
        }
    }

    private String mergeFormData(String currentFormData, JsonNode changes) {
        try {
            JsonNode current = objectMapper.readTree(currentFormData);
            if (!(current instanceof ObjectNode currentObject)) {
                throw new IllegalStateException("Existing application form must be a JSON object.");
            }
            deepMerge(currentObject, changes);
            return objectMapper.writeValueAsString(currentObject);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("Could not merge amendment changes.", exception);
        }
    }

    private void deepMerge(ObjectNode target, JsonNode source) {
        source.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                return;
            }
            JsonNode existing = target.get(entry.getKey());
            if (value.isObject() && existing != null && existing.isObject()) {
                deepMerge((ObjectNode) existing, value);
            } else {
                target.set(entry.getKey(), value);
            }
        });
    }

    private Decision parseDecision(String decisionType) {
        try {
            return Decision.valueOf(decisionType);
        } catch (IllegalArgumentException exception) {
            throw new ReviewRequestInvalidException("decisionType must be APPROVE or REJECT: " + decisionType);
        }
    }
}
