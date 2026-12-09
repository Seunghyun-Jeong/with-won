package com.withwon.employee.incident.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AnalysisStatus;
import com.withwon.domain.application.Application;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentViewGrant;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.supplement.SupplementResponse;
import com.withwon.domain.supplement.SupplementResponseRepository;
import com.withwon.domain.transaction.IncidentDamageProjection;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.employee.incident.controller.IncidentNotFoundException;
import com.withwon.employee.incident.dto.AmendmentRequestSummaryResponse;
import com.withwon.employee.incident.dto.AnalysisSummaryResponse;
import com.withwon.employee.incident.dto.ApplicationFormVersionSummaryResponse;
import com.withwon.employee.incident.dto.ApplicationSummaryResponse;
import com.withwon.employee.incident.dto.AssignmentResponse;
import com.withwon.employee.incident.dto.DamageSummaryResponse;
import com.withwon.employee.incident.dto.DecisionSummaryResponse;
import com.withwon.employee.incident.dto.EmployeeCustomerProfileResponse;
import com.withwon.employee.incident.dto.EmployeeIncidentDetailResponse;
import com.withwon.employee.incident.dto.EmployeeIncidentListItemResponse;
import com.withwon.employee.incident.dto.EmployeeIncidentListResponse;
import com.withwon.employee.incident.dto.IncidentSummaryResponse;
import com.withwon.employee.incident.dto.NoteResponse;
import com.withwon.employee.incident.dto.PermissionsResponse;
import com.withwon.employee.incident.dto.RefundResultSummaryResponse;
import com.withwon.employee.incident.dto.ReportDetailResponse;
import com.withwon.employee.incident.dto.ReportSummaryResponse;
import com.withwon.employee.incident.dto.SupplementCustomerReplyResponse;
import com.withwon.employee.incident.dto.SupplementEvidenceFileResponse;
import com.withwon.employee.incident.dto.SupplementRequestSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class EmployeeIncidentService {

    // 보완요청 마감까지 이 시간 이내로 남으면 "임박"으로 집계한다.
    private static final long URGENT_WINDOW_HOURS = 24;

    private final EmployeeRepository employeeRepository;
    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final SupplementRequestRepository supplementRequestRepository;
    private final AmendmentRequestRepository amendmentRequestRepository;
    private final ApplicationFormVersionRepository applicationFormVersionRepository;
    private final ApplicationReviewRepository applicationReviewRepository;
    private final AiAnalysisVersionRepository aiAnalysisVersionRepository;
    private final RefundResultRecordRepository refundResultRecordRepository;
    private final AuditLogRepository auditLogRepository;
    private final TransactionRepository transactionRepository;
    private final AnalysisQueryService analysisQueryService;
    private final SupplementResponseRepository supplementResponseRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final DecisionRepository decisionRepository;
    private final StatusHistoryRepository statusHistoryRepository;
    private final ObjectMapper objectMapper;
    private final EmployeeIncidentAccessService incidentAccess;

    public EmployeeIncidentService(EmployeeRepository employeeRepository,
                                   IncidentRepository incidentRepository,
                                   ApplicationRepository applicationRepository,
                                   SupplementRequestRepository supplementRequestRepository,
                                   AmendmentRequestRepository amendmentRequestRepository,
                                   ApplicationFormVersionRepository applicationFormVersionRepository,
                                   ApplicationReviewRepository applicationReviewRepository,
                                   AiAnalysisVersionRepository aiAnalysisVersionRepository,
                                   RefundResultRecordRepository refundResultRecordRepository,
                                   AuditLogRepository auditLogRepository,
                                   TransactionRepository transactionRepository,
                                   AnalysisQueryService analysisQueryService,
                                   SupplementResponseRepository supplementResponseRepository,
                                   EvidenceVersionRepository evidenceVersionRepository,
                                   DecisionRepository decisionRepository,
                                   StatusHistoryRepository statusHistoryRepository,
                                   ObjectMapper objectMapper,
                                   EmployeeIncidentAccessService incidentAccess) {
        this.employeeRepository = employeeRepository;
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.supplementRequestRepository = supplementRequestRepository;
        this.amendmentRequestRepository = amendmentRequestRepository;
        this.applicationFormVersionRepository = applicationFormVersionRepository;
        this.applicationReviewRepository = applicationReviewRepository;
        this.aiAnalysisVersionRepository = aiAnalysisVersionRepository;
        this.refundResultRecordRepository = refundResultRecordRepository;
        this.auditLogRepository = auditLogRepository;
        this.transactionRepository = transactionRepository;
        this.analysisQueryService = analysisQueryService;
        this.supplementResponseRepository = supplementResponseRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.decisionRepository = decisionRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.objectMapper = objectMapper;
        this.incidentAccess = incidentAccess;
    }

    public EmployeeIncidentListResponse search(
            Long requesterEmployeeId,
            String keyword,
            FraudType fraudType,
            String status,
            String applicationType,
            String assignmentStatus,
            LocalDateTime startDate,
            LocalDateTime endDate,
            Pageable pageable) {
        Employee requester = employeeRepository.findById(requesterEmployeeId)
                .orElseThrow(() -> new IllegalStateException("Authenticated employee not found."));

        Page<Incident> page = incidentRepository.search(
                blankToNull(keyword), fraudType == null ? null : fraudType.name(),
                blankToNull(status), blankToNull(applicationType),
                toAssignedFlag(assignmentStatus), startDate, endDate, pageable);

        // deadline은 건별 조회라 N+1이다(페이지 크기가 작아 당장은 괜찮지만 느려지면 배치 조회로 바꿀 것).
        // 나머지 열은 페이지의 사건 id로 한 번씩만 조회한다.
        List<Long> incidentIds = page.getContent().stream().map(Incident::getId).toList();
        Map<Long, BigDecimal> damageAmounts = Map.of();
        Map<Long, List<Application>> applications = Map.of();
        Map<Long, AnalysisStatus> analysisStatuses = Map.of();
        Map<Long, FraudType> fraudTypes = Map.of();
        if (!incidentIds.isEmpty()) {
            damageAmounts = transactionRepository.sumSelectedOutgoingByIncident(incidentIds).stream()
                    .collect(Collectors.toMap(IncidentDamageProjection::getIncidentId, IncidentDamageProjection::getTotalAmount));
            applications = applicationRepository.findAllByIncident_IdInOrderByIdAsc(incidentIds).stream()
                    .collect(Collectors.groupingBy(a -> a.getIncident().getId()));
            analysisStatuses = analysisQueryService.analysisStatuses(incidentIds);
            fraudTypes = analysisQueryService.fraudTypes(incidentIds);
        }
        Map<Long, BigDecimal> damageAmountOf = damageAmounts;
        Map<Long, List<Application>> applicationsOf = applications;
        Map<Long, AnalysisStatus> analysisStatusOf = analysisStatuses;
        Map<Long, FraudType> fraudTypeOf = fraudTypes;
        List<EmployeeIncidentListItemResponse> content = page.getContent().stream()
                .map(incident -> EmployeeIncidentListItemResponse.from(
                        incident, supplementRequestRepository.findEarliestPendingDueAt(incident.getId()),
                        analysisStatusOf.get(incident.getId()), fraudTypeOf.get(incident.getId()),
                        damageAmountOf.get(incident.getId()),
                        applicationsOf.getOrDefault(incident.getId(), List.of())))
                .toList();

        LocalDateTime urgentThreshold = LocalDateTime.now().plusHours(URGENT_WINDOW_HOURS);
        return EmployeeIncidentListResponse.of(
                requester,
                incidentRepository.countGroupedByStatus(),
                incidentRepository.countUrgent(urgentThreshold),
                incidentRepository.countByStatusNotAndAssignedEmployeeIsNull("DRAFT"),
                content,
                page);
    }

    // 담당 직원도, 열람 권한이 있는 직원도 아니면 사건 요약·권한 정보만 내려주고 고객 정보/신청서/기한/이력은 비운다.
    @Transactional
    public EmployeeIncidentDetailResponse getDetail(Long incidentId, Long requesterEmployeeId,
                                                    Set<String> includes, Long applicationId, Long versionId,
                                                    Long reportId) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(IncidentNotFoundException::new);
        auditLogRepository.save(AuditLog.of(incidentId, requesterEmployeeId, "VIEW", "INCIDENT", incidentId));
        boolean assignedToMe = incident.getAssignedEmployee() != null
                && incident.getAssignedEmployee().getId().equals(requesterEmployeeId);
        var viewGrant = assignedToMe ? Optional.<IncidentViewGrant>empty()
                : incidentAccess.findActiveGrant(requesterEmployeeId, incidentId);

        IncidentSummaryResponse summary = IncidentSummaryResponse.from(incident);
        if (!assignedToMe && viewGrant.isEmpty()) {
            return new EmployeeIncidentDetailResponse(
                    summary, AssignmentResponse.from(incident), null, List.of(), null, null, PermissionsResponse.notAssigned(),
                    null, List.of(), List.of(), List.of(), List.of(), List.of(), null, null, List.of(),
                    List.of(), false, false, incident.getVersion());
        }

        List<OutgoingTransactionProjection> selectedTransactions = transactionRepository.findSelectedOutgoing(incidentId);
        List<String> maskedDebitAccounts = selectedTransactions.stream()
                .map(OutgoingTransactionProjection::getCustomerAccountNumber)
                .map(AccountNumbers::digits)
                .filter(number -> number != null && number.length() > 4)
                .map(number -> "•••-•••-" + number.substring(number.length() - 4))
                .distinct()
                .toList();
        EmployeeCustomerProfileResponse customerProfile =
                EmployeeCustomerProfileResponse.from(incident.getCustomer(), maskedDebitAccounts);
        List<ApplicationSummaryResponse> applications = applicationRepository
                .findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .map(ApplicationSummaryResponse::from)
                .toList();
        LocalDateTime deadline = supplementRequestRepository.findEarliestPendingDueAt(incidentId);

        DamageSummaryResponse damageSummary = DamageSummaryResponse.from(
                selectedTransactions,
                transactionRepository.findConfirmed(incidentId));

        List<SupplementRequestSummaryResponse> supplementRequests = includes.contains("SUPPLEMENTS")
                ? toSupplementSummaries(supplementRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(incidentId))
                : List.of();
        List<AmendmentRequestSummaryResponse> amendmentRequests = includes.contains("AMENDMENTS")
                ? amendmentRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(incidentId).stream()
                        .map(AmendmentRequestSummaryResponse::from).toList()
                : List.of();
        List<ApplicationFormVersionSummaryResponse> applicationFormVersions = includes.contains("APPLICATION_VERSIONS")
                ? applicationFormVersionRepository
                        .findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(incidentId).stream()
                        .filter(version -> applicationId == null || version.getApplication().getId().equals(applicationId))
                        .filter(version -> versionId == null || version.getId().equals(versionId))
                        .map(ApplicationFormVersionSummaryResponse::from).toList()
                : List.of();
        List<NoteResponse> notes = includes.contains("NOTES")
                ? applicationReviewRepository.findAllByIncidentIdAndReviewTypeOrderByIdAsc(incidentId, "NOTE").stream()
                        .map(NoteResponse::from).toList()
                : List.of();
        List<ReportSummaryResponse> reports = includes.contains("REPORTS")
                ? applicationReviewRepository.findAllByIncidentIdAndReviewTypeOrderByIdAsc(incidentId, "REPORT").stream()
                        .map(ReportSummaryResponse::from).toList()
                : List.of();
        ReportDetailResponse reportDetail = reportId == null ? null
                : applicationReviewRepository.findById(reportId)
                        .filter(review -> review.getIncidentId().equals(incidentId) && "REPORT".equals(review.getReviewType()))
                        .map(ReportDetailResponse::from)
                        .orElse(null);

        AnalysisSummaryResponse analysisSummary = aiAnalysisVersionRepository
                .findTopByIncidentIdOrderByVersionNoDesc(incidentId)
                .map(AnalysisSummaryResponse::from)
                .orElse(null);
        List<RefundResultSummaryResponse> refund = refundResultRecordRepository
                .findAllByIncident_IdOrderByVersionNoDesc(incidentId).stream()
                .map(RefundResultSummaryResponse::from)
                .toList();
        List<DecisionSummaryResponse> decisionSummaries = includes.contains("DECISIONS")
                ? decisionRepository.findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(incidentId)
                        .stream().map(DecisionSummaryResponse::from).toList()
                : List.of();

        return new EmployeeIncidentDetailResponse(
                summary, AssignmentResponse.from(incident), customerProfile, applications, deadline, damageSummary,
                assignedToMe ? PermissionsResponse.assigned() : PermissionsResponse.viewer(),
                viewGrant.map(IncidentViewGrant::getViewUntil).orElse(null),
                applicationFormVersions, supplementRequests, amendmentRequests,
                notes, reports, reportDetail, analysisSummary, refund, decisionSummaries,
                applications.stream().filter(a -> "REFUND".equals(a.applicationType()))
                        .anyMatch(a -> statusHistoryRepository.existsByApplicationIdAndEventType(a.applicationId(), "REFUND_BRANCH_NOTICE")),
                applications.stream().filter(a -> "COMPENSATION".equals(a.applicationType()))
                        .anyMatch(a -> statusHistoryRepository.existsByApplicationIdAndEventType(a.applicationId(), "COMPENSATION_BRANCH_PAID")),
                incident.getVersion());
    }

    // 답변과 증빙 버전은 각각 한 번에 읽어 요청 수만큼 쿼리가 늘지 않게 한다.
    private List<SupplementRequestSummaryResponse> toSupplementSummaries(List<SupplementRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        List<SupplementResponse> responses = supplementResponseRepository
                .findAllBySupplementRequest_IdInOrderBySubmittedAtAsc(requests.stream().map(SupplementRequest::getId).toList());
        Map<Long, List<Long>> versionIdsByResponse = responses.stream().collect(Collectors.toMap(
                SupplementResponse::getId, response -> parseIdList(response.getEvidenceVersionIds())));
        List<Long> allVersionIds = versionIdsByResponse.values().stream().flatMap(List::stream).distinct().toList();
        Map<Long, EvidenceVersion> versions = allVersionIds.isEmpty() ? Map.of()
                : evidenceVersionRepository.findAllById(allVersionIds).stream()
                        .collect(Collectors.toMap(EvidenceVersion::getId, version -> version));

        Map<Long, List<SupplementCustomerReplyResponse>> repliesByRequest = responses.stream().collect(
                Collectors.groupingBy(SupplementResponse::getSupplementRequestId,
                        Collectors.mapping(response -> SupplementCustomerReplyResponse.from(response,
                                versionIdsByResponse.get(response.getId()).stream()
                                        .map(versionId -> SupplementEvidenceFileResponse.from(
                                                requireVersion(versions, response.getId(), versionId))).toList()),
                                Collectors.toList())));
        return requests.stream()
                .map(request -> SupplementRequestSummaryResponse.from(request,
                        parseRequestedItems(request.getRequiredItems()),
                        repliesByRequest.getOrDefault(request.getId(), List.of())))
                .toList();
    }

    private EvidenceVersion requireVersion(Map<Long, EvidenceVersion> versions, Long responseId, Long versionId) {
        EvidenceVersion version = versions.get(versionId);
        if (version == null) {
            throw new IllegalStateException(
                    "보완 답변(" + responseId + ")이 가리키는 증빙 버전(" + versionId + ")이 없습니다.");
        }
        return version;
    }

    // required_items는 NULL을 허용하며 요청 자료 없음을 뜻한다.
    private List<String> parseRequestedItems(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception exception) {
            throw new IllegalStateException("보완 요청 자료(requiredItems)를 파싱할 수 없습니다.", exception);
        }
    }

    private List<Long> parseIdList(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() { });
        } catch (Exception exception) {
            throw new IllegalStateException("보완 답변 증빙 버전(evidenceVersionIds)을 파싱할 수 없습니다.", exception);
        }
    }

    private Boolean toAssignedFlag(String assignmentStatus) {
        if (assignmentStatus == null || assignmentStatus.isBlank()) {
            return null;
        }
        return switch (assignmentStatus) {
            case "ASSIGNED" -> Boolean.TRUE;
            case "UNASSIGNED" -> Boolean.FALSE;
            default -> throw new IllegalArgumentException(
                    "assignmentStatus must be ASSIGNED or UNASSIGNED.");
        };
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
