package com.withwon.customer.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 업로드 서류 사전 점검 상태 조회(피해-27). 업로드와 다음 버튼은 팀원 API이고 여기는 점검 상태만 준다. */
@RestController
@RequestMapping("/api/v1/customer/incidents/{incidentId}/evidences/prechecks")
public class CustomerEvidencePrecheckController {

    private final UploadPrecheckQueryService queryService;

    public CustomerEvidencePrecheckController(UploadPrecheckQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UploadPrecheckReport> read(Authentication authentication, @PathVariable Long incidentId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return ResponseEntity.ok(queryService.read(principal.userId(), incidentId));
    }
}
