package com.withwon.customer.incident.controller;

import com.withwon.auth.AuthSessionService.SessionPrincipal;
import com.withwon.customer.incident.service.CustomerRefundAccountHistory;
import com.withwon.customer.incident.service.CustomerRefundAccountHistory.HistoryEntry;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class CustomerRefundAccountHistoryController {
    private final CustomerRefundAccountHistory history;

    public CustomerRefundAccountHistoryController(CustomerRefundAccountHistory history) {
        this.history = history;
    }

    @GetMapping("/api/v1/customer/refund-accounts/history")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<HistoryEntry>> recent(@AuthenticationPrincipal SessionPrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.recent(principal.userId()));
    }
}
