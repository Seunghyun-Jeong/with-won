package com.withwon.customer.incident.controller;

import java.util.List;

public record SupplementResponseRequest(
        List<ApplicationUpdate> applicationUpdates,
        String message,
        List<Long> evidenceVersionIds,
        Long version
) {
    /** Uses the same shape as the CUS-04 relief application form. */
    public record ApplicationUpdate(Long applicationId, ReliefApplicationFormRequest compensationForm) {
    }
}
