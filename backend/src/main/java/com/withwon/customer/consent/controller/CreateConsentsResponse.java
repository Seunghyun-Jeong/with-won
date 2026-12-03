package com.withwon.customer.consent.controller;

import com.withwon.customer.consent.service.CustomerConsentService.AgreedConsents;
import com.withwon.customer.incident.controller.CustomerIncidentConsentResponse;

import java.time.LocalDateTime;
import java.util.List;

public record CreateConsentsResponse(
        List<CustomerIncidentConsentResponse> consents,
        LocalDateTime agreedAt,
        Long version
) {

    public static CreateConsentsResponse from(AgreedConsents agreed) {
        return new CreateConsentsResponse(
                agreed.consents().stream().map(CustomerIncidentConsentResponse::from).toList(),
                agreed.agreedAt(),
                agreed.incident().getVersion());
    }
}
