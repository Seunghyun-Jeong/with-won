package com.withwon.customer.incident.controller;

import java.time.LocalDateTime;
import java.util.List;

public record SubmitIncidentResponse(
        String incidentNumber,
        List<Long> applicationIds,
        LocalDateTime submittedAt,
        /**
         * Reserved for a future AI job-group contract. CUS-17 does not create
         * an AI job until BE-1 and BE-2 agree on the batch lifecycle.
         */
        Long analysisJobId,
        Long version
) {
}
