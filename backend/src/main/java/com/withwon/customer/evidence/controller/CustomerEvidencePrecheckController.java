package com.withwon.customer.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.integration.ai.dto.ConfirmationRequest;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.service.UploadConfirmationService;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import com.withwon.integration.ai.service.UploadPrecheckRetryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 업로드 서류 사전 점검 상태 조회와 서류 내용 확인, 점검 재시도(피해-27). 업로드와 다음 버튼은 팀원 API이고 여기는 점검 상태와 확인만 준다. */
@RestController
@RequestMapping("/api/v1/customer/incidents/{incidentId}/evidences")
public class CustomerEvidencePrecheckController {

    private final UploadPrecheckQueryService queryService;
    private final UploadConfirmationService confirmationService;
    private final UploadPrecheckRetryService retryService;

    public CustomerEvidencePrecheckController(UploadPrecheckQueryService queryService, UploadConfirmationService confirmationService,
            UploadPrecheckRetryService retryService) {
        this.queryService = queryService;
        this.confirmationService = confirmationService;
        this.retryService = retryService;
    }

    @GetMapping("/prechecks")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UploadPrecheckReport> read(Authentication authentication, @PathVariable Long incidentId) {
        return ResponseEntity.ok(queryService.read(customerId(authentication), incidentId));
    }

    @PostMapping("/{evidenceFileId}/confirmation")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UploadPrecheckReport> confirm(Authentication authentication, @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId, @RequestBody ConfirmationRequest request) {
        return ResponseEntity.ok(confirmationService.confirm(customerId(authentication), incidentId, evidenceFileId, request));
    }

    @PostMapping("/{evidenceFileId}/precheck/retry")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UploadPrecheckReport> retry(Authentication authentication, @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId) {
        return ResponseEntity.ok(retryService.retry(customerId(authentication), incidentId, evidenceFileId));
    }

    private static long customerId(Authentication authentication) {
        return ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
    }
}
