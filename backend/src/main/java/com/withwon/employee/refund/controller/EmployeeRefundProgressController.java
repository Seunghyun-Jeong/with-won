package com.withwon.employee.refund.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.refund.service.RefundProgressService;
import com.withwon.employee.result.controller.ApplicationProgressRequest;
import com.withwon.employee.result.controller.ApplicationProgressResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/refund")
public class EmployeeRefundProgressController {

    private final RefundProgressService service;

    public EmployeeRefundProgressController(RefundProgressService service) {
        this.service = service;
    }

    // 금감원 환급 결정을 받은 뒤 영업점에 환급금 지급을 통지한다. 지급 완료 결과는 외부(현재는 모의 응답)에서 온다.
    @PostMapping("/branch-notice")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ApplicationProgressResponse notifyBranch(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody ApplicationProgressRequest request) {
        Long employeeId = ((AuthSessionService.SessionPrincipal) authentication.getPrincipal()).userId();
        return service.notifyBranch(employeeId, incidentId, request.version());
    }
}
