package com.withwon.employee.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.evidence.service.EmployeeEvidenceLineService;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 근거 하이라이트: 직원 웹 "근거 확인 필요" 팝업이 근거 줄의 원본 위치를 보여 주려고 부른다.
@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/evidence-versions/{evidenceVersionId}")
public class EmployeeEvidenceLineController {

    private final EmployeeEvidenceLineService service;

    public EmployeeEvidenceLineController(EmployeeEvidenceLineService service) {
        this.service = service;
    }

    @GetMapping("/lines")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public EmployeeEvidenceLineService.Lines lines(Authentication authentication, @PathVariable Long incidentId,
                               @PathVariable Long evidenceVersionId, @RequestParam List<Integer> seq) {
        return service.lines(userId(authentication), incidentId, evidenceVersionId, seq);
    }

    @GetMapping("/pages/{page}")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<byte[]> page(Authentication authentication, @PathVariable Long incidentId,
                                       @PathVariable Long evidenceVersionId, @PathVariable int page) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .header("X-Content-Type-Options", "nosniff")
                .body(service.pagePng(userId(authentication), incidentId, evidenceVersionId, page));
    }

    private static Long userId(Authentication authentication) {
        return ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
    }
}
