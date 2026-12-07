package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.incident.CustomerIncidentService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.evidence.EvidenceQueryService;
import com.withwon.customer.incident.service.CustomerIncidentDraftService;
import com.withwon.customer.incident.service.CustomerIncidentDraftUpdateService;
import com.withwon.customer.transaction.controller.CustomerTransactionPageResponse;
import com.withwon.customer.transaction.controller.CustomerTransactionResponse;
import com.withwon.customer.transaction.service.CustomerTransactionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/customer/incidents")
public class CustomerIncidentController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> DETAIL_INCLUDES = Set.of(
            "SUPPLEMENTS", "AMENDMENTS", "VERSIONS");

    private final CustomerIncidentService customerIncidentService;
    private final EvidenceQueryService evidenceQueryService;
    private final CustomerIncidentDraftService draftService;
    private final CustomerIncidentDraftUpdateService draftUpdateService;
    private final com.withwon.customer.incident.service.CustomerSupplementResponseService supplementResponseService;
    private final CustomerTransactionService transactionService;
    private final com.withwon.customer.incident.service.CustomerIncidentSubmitService submitService;

    public CustomerIncidentController(CustomerIncidentService customerIncidentService,
                                      EvidenceQueryService evidenceQueryService,
                                      CustomerIncidentDraftService draftService,
                                      CustomerIncidentDraftUpdateService draftUpdateService,
                                      com.withwon.customer.incident.service.CustomerSupplementResponseService supplementResponseService,
                                      CustomerTransactionService transactionService,
                                      com.withwon.customer.incident.service.CustomerIncidentSubmitService submitService) {
        this.customerIncidentService = customerIncidentService;
        this.evidenceQueryService = evidenceQueryService;
        this.draftService = draftService;
        this.draftUpdateService = draftUpdateService;
        this.supplementResponseService = supplementResponseService;
        this.transactionService = transactionService;
        this.submitService = submitService;
    }

    @org.springframework.web.bind.annotation.PostMapping("/{incidentId}/submit")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<SubmitIncidentResponse> submit(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @org.springframework.web.bind.annotation.RequestBody SubmitIncidentRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(submitService.submit(principal.userId(), incidentId, request, idempotencyKey));
    }

    @GetMapping("/{incidentId}/available-transactions")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerTransactionPageResponse> availableTransactions(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            @RequestParam(required = false) Long accountId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be non-negative and size must be between 1 and 100.");
        }
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var transactions = transactionService.findAvailableTransactions(
                principal.userId(), incidentId, startDate, endDate, accountId, page, size)
                .map(CustomerTransactionResponse::from);
        return ResponseEntity.ok(CustomerTransactionPageResponse.from(transactions));
    }

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerIncidentListResponse> list(
            Authentication authentication,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must not be negative.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and 100.");
        }

        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        var incidents = customerIncidentService.findCustomerIncidents(principal.userId(), status, pageable);
        var statuses = customerIncidentService.findCustomerApplicationStatuses(principal.userId(),
                incidents.getContent().stream().map(Incident::getId).toList());
        return ResponseEntity.ok(CustomerIncidentListResponse.from(incidents.map(incident ->
                CustomerIncidentListItemResponse.from(incident, statuses.getOrDefault(incident.getId(), Map.of())))));
    }

    @GetMapping("/drafts/latest")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerIncidentListItemResponse> latestSavedDraft(Authentication authentication) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return customerIncidentService.findLatestSavedDraft(principal.userId())
                .map(CustomerIncidentListItemResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{incidentId}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Transactional(readOnly = true)
    public ResponseEntity<CustomerIncidentDetailResponse> detail(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestParam(required = false) Set<String> include,
            @RequestParam(required = false) Long applicationId,
            @RequestParam(required = false) Long versionId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        validateOptionalId("applicationId", applicationId);
        validateOptionalId("versionId", versionId);
        Set<String> requestedIncludes = normalizeIncludes(include);
        boolean includeAll = requestedIncludes.isEmpty();
        var incident = customerIncidentService.findCustomerIncident(principal.userId(), incidentId)
                .orElseThrow(IncidentNotFoundException::new);
        var incidentApplications = customerIncidentService
                .findCustomerApplications(principal.userId(), incidentId)
                .stream()
                .filter(application -> applicationId == null || applicationId.equals(application.getId()))
                .toList();
        var applications = incidentApplications
                .stream()
                .map(com.withwon.customer.intake.controller.CreatedApplicationResponse::from)
                .toList();
        var results = incidentApplications
                .stream()
                .map(CustomerIncidentResultResponse::from)
                .toList();
        var consents = customerIncidentService.findCustomerConsents(principal.userId(), incidentId)
                .stream()
                .map(CustomerIncidentConsentResponse::from)
                .toList();
        var supplementRequests = includeAll || requestedIncludes.contains("SUPPLEMENTS")
                ? customerIncidentService.findCustomerSupplementRequests(principal.userId(), incidentId)
                .stream().filter(request -> !"DRAFT".equals(request.getStatus()))
                .map(CustomerIncidentSupplementResponse::from).toList()
                : java.util.List.<CustomerIncidentSupplementResponse>of();
        var amendmentRequests = includeAll || requestedIncludes.contains("AMENDMENTS")
                ? customerIncidentService.findCustomerAmendmentRequests(principal.userId(), incidentId)
                .stream().map(CustomerIncidentAmendmentResponse::from).toList()
                : java.util.List.<CustomerIncidentAmendmentResponse>of();
        var refundResults = customerIncidentService.findCustomerRefundResults(principal.userId(), incidentId)
                .stream()
                .map(CustomerIncidentRefundResponse::from)
                .toList();
        var evidenceFiles = evidenceQueryService
                .findIncidentEvidenceFiles(principal.userId(), incidentId)
                .stream()
                .map(CustomerIncidentEvidenceResponse::from)
                .toList();
        var incidentTransactions = customerIncidentService
                .findCustomerIncidentTransactions(principal.userId(), incidentId)
                .stream()
                .map(CustomerIncidentTransactionResponse::from)
                .toList();
        var includeVersions = includeAll || requestedIncludes.contains("VERSIONS") || versionId != null;
        var applicationFormVersions = includeVersions
                ? customerIncidentService.findCustomerApplicationFormVersions(principal.userId(), incidentId)
                .stream()
                .filter(version -> versionId == null || versionId.equals(version.getId()))
                .map(CustomerIncidentFormVersionResponse::from).toList()
                : java.util.List.<CustomerIncidentFormVersionResponse>of();
        return ResponseEntity.ok(CustomerIncidentDetailResponse.from(
                incident, applications, customerIncidentService.customerApplicationStatuses(incidentId, incidentApplications),
                consents, supplementRequests, amendmentRequests, refundResults,
                results, evidenceFiles, incidentTransactions, applicationFormVersions));
    }

    private Set<String> normalizeIncludes(Set<String> include) {
        if (include == null || include.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = include.stream()
                .map(value -> value == null ? "" : value.trim().toUpperCase(Locale.ROOT))
                .filter(value -> !value.isBlank())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!DETAIL_INCLUDES.containsAll(normalized)) {
            throw new IllegalArgumentException("include must contain only SUPPLEMENTS, AMENDMENTS, or VERSIONS.");
        }
        return normalized;
    }

    private void validateOptionalId(String name, Long value) {
        if (value != null && value < 1) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/{incidentId}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> deleteDraft(
            Authentication authentication,
            @PathVariable Long incidentId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        draftService.deleteDraft(principal.userId(), incidentId);
        return ResponseEntity.noContent().build();
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{incidentId}/draft")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UpdateIncidentDraftResponse> updateDraft(
            Authentication authentication,
            @PathVariable Long incidentId,
            @Valid @org.springframework.web.bind.annotation.RequestBody UpdateIncidentDraftRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var updated = draftUpdateService.update(principal.userId(), incidentId, request);
        return ResponseEntity.ok(UpdateIncidentDraftResponse.from(
                updated.incident(), updated.applications(), updated.savedAt(), updated.selectedCount(),
                updated.selectedAmount().longValueExact(), updated.version()));
    }

    @org.springframework.web.bind.annotation.PostMapping(
            "/{incidentId}/supplement-requests/{supplementRequestId}/responses")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<SupplementResponseResult> submitSupplementResponse(
            Authentication authentication,
            @PathVariable Long incidentId,
            @PathVariable Long supplementRequestId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @org.springframework.web.bind.annotation.RequestBody SupplementResponseRequest request) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var response = supplementResponseService.submit(
                principal.userId(), incidentId, supplementRequestId, request, idempotencyKey);
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(SupplementResponseResult.from(response));
    }
}
