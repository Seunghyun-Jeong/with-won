package com.withwon.customer.incident.controller;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SubmitIncidentRequest(
        @NotNull List<Long> applicationIds,
        SubmissionConsent submissionConsent,
        @NotNull Long version
) {
    public SubmitIncidentRequest(List<Long> applicationIds, Long version) {
        this(applicationIds, null, version);
    }

    public record SubmissionConsent(String consentVersion, boolean agreed) {}
}
