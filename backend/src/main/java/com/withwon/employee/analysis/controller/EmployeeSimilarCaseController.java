package com.withwon.employee.analysis.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.analysis.service.EmployeeSimilarCaseService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 비슷한 사례 조회와 AI 비교 설명 요청. 시트 API명세서에 행 없음.
 * 설명 작업의 상태는 기존 EMP-07(GET /jobs/{jobId})로 폴링하고, 실패한 작업의 재시도는 EMP-08(POST /jobs/{jobId}/retry)이다.
 */
@RestController
@RequestMapping("/api/v1/employee")
public class EmployeeSimilarCaseController {

    private final EmployeeSimilarCaseService service;

    public EmployeeSimilarCaseController(EmployeeSimilarCaseService service) {
        this.service = service;
    }

    @GetMapping("/incidents/{incidentId}/similar-cases")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public SimilarCasesResponse get(Authentication authentication, @PathVariable Long incidentId) {
        return service.get(employeeId(authentication), incidentId);
    }

    @PostMapping("/incidents/{incidentId}/similar-cases/explanations")
    @PreAuthorize("hasRole('EMPLOYEE')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AiJobResponse requestExplanation(Authentication authentication, @PathVariable Long incidentId) {
        return service.requestExplanation(employeeId(authentication), incidentId);
    }

    private static Long employeeId(Authentication authentication) {
        return ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
    }
}
