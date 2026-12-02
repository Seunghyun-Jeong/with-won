package com.withwon.employee.compensation.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.compensation.service.CompensationCalculationService;
import com.withwon.employee.compensation.service.CompensationCheckItemService;
import com.withwon.employee.compensation.service.CompensationReviewService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee/applications/{applicationId}/compensation")
public class EmployeeCompensationController {

    private final CompensationCheckItemService checkItemService;
    private final CompensationReviewService reviewService;
    private final CompensationCalculationService calculationService;

    public EmployeeCompensationController(CompensationCheckItemService checkItemService,
            CompensationReviewService reviewService, CompensationCalculationService calculationService) {
        this.checkItemService = checkItemService;
        this.reviewService = reviewService;
        this.calculationService = calculationService;
    }

    // EMP-28.
    @GetMapping("/check-items")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public CompensationCheckItemsResponse getCheckItems(Authentication authentication, @PathVariable Long applicationId) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return checkItemService.get(principal.userId(), applicationId);
    }

    // EMP-29.
    @PutMapping("/review")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public CompensationReviewResponse review(Authentication authentication, @PathVariable Long applicationId,
            @Valid @RequestBody CompensationReviewRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return reviewService.review(principal.userId(), applicationId, request);
    }

    // EMP-31.
    @PostMapping("/calculation")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public CalculateCompensationResponse calculate(Authentication authentication, @PathVariable Long applicationId,
            @Valid @RequestBody CalculateCompensationRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return calculationService.calculate(principal.userId(), applicationId, request);
    }
}
