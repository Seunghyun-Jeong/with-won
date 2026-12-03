package com.withwon.customer.incident.controller;

import com.withwon.customer.incident.service.CustomerIncidentDraftUpdateService.UpdatedDraft;
import com.withwon.customer.intake.controller.CreatedApplicationResponse;

import java.time.LocalDateTime;
import java.util.List;

public record UpdateIncidentDraftResponse(
        Long incidentId,
        List<CreatedApplicationResponse> applications,
        int selectedTransactionCount,
        long totalSelectedAmount,
        LocalDateTime savedAt,
        Long version
) {

    public static UpdateIncidentDraftResponse from(UpdatedDraft updated) {
        return new UpdateIncidentDraftResponse(
                updated.incident().getId(),
                updated.applications().stream().map(CreatedApplicationResponse::from).toList(),
                updated.selectedTransactionCount(),
                updated.totalSelectedAmount(),
                updated.savedAt(),
                updated.incident().getVersion());
    }
}
