package com.withwon.customer.incident.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.customer.incident.controller.ReliefApplicationFormRequest.RefundAssetAccount;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

@Service
public class CustomerRefundAccountHistory {
    private final ApplicationFormVersionRepository versions;
    private final ObjectMapper objectMapper;

    public CustomerRefundAccountHistory(ApplicationFormVersionRepository versions, ObjectMapper objectMapper) {
        this.versions = versions;
        this.objectMapper = objectMapper;
    }

    public List<HistoryEntry> recent(Long customerId) {
        var entries = new LinkedHashMap<AccountKey, HistoryEntry>();
        for (var version : versions.findRecentCustomerSubmissions(customerId, PageRequest.of(0, 50))) {
            readAccount(version).ifPresent(account -> {
                String number = account.accountInfo().replaceAll("[\\s-]", "");
                var key = new AccountKey(account.financialInstitution(), number);
                entries.putIfAbsent(key, new HistoryEntry(version.getId(),
                        account.financialInstitution(), mask(number)));
            });
        }
        return List.copyOf(entries.values());
    }

    RefundAssetAccount resolve(Long customerId, Long versionId) {
        return versions.findCustomerSubmission(customerId, versionId)
                .flatMap(this::readAccount)
                .orElseThrow(() -> new IllegalArgumentException("Refund account source is unavailable."));
    }

    private Optional<RefundAssetAccount> readAccount(ApplicationFormVersion version) {
        try {
            JsonNode form = objectMapper.readTree(version.getFormData());
            JsonNode account = form.path("refundAssetAccount");
            String institution = text(account, "financialInstitution");
            String number = text(account, "accountInfo");
            String holder = text(account, "holderName");
            if (number.isEmpty()) {
                number = text(form, "refundAccountNumber");
            }
            if (institution.isEmpty() || number.replaceAll("[\\s-]", "").isEmpty() || holder.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new RefundAssetAccount(institution, number, holder));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.textValue().strip() : "";
    }

    private String mask(String number) {
        return number.length() > 4 ? "****" + number.substring(number.length() - 4) : "****";
    }

    private record AccountKey(String financialInstitution, String number) {}

    public record HistoryEntry(Long sourceVersionId, String financialInstitution, String maskedAccountNumber) {}
}
