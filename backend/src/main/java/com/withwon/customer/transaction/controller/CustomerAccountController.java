package com.withwon.customer.transaction.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.account.AccountRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
public class CustomerAccountController {
    private final AccountRepository accounts;

    public CustomerAccountController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/customer/accounts")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<CustomerAccount> accounts(Authentication authentication) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return accounts.findAllByCustomer_IdAndActiveTrueOrderByIdAsc(principal.userId()).stream()
                .map(account -> new CustomerAccount(account.getId(), account.getAccountNumber(), account.getBalance()))
                .toList();
    }

    public record CustomerAccount(Long accountId, String accountNumber, BigDecimal balance) {}
}
