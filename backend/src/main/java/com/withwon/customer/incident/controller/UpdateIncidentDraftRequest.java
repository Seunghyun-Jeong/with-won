package com.withwon.customer.incident.controller;

import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public record UpdateIncidentDraftRequest(
        List<String> applicationTypes,
        String incidentDescription,
        ReliefApplicationFormRequest reliefApplicationForm,
        String transactionSelectionMode,
        List<Long> transactionIds,
        List<Long> compensationTransactionIds,
        CompensationForm compensationForm,
        Map<String, Object> customerDraft,
        Long refundAccountSourceVersionId,
        @NotNull Long version
) {

    public record CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                   String schemaVersion, List<CheckAnswer> answers,
                                   Map<String, String> questionnaire, List<Transfer> evidenceTransfers) {
        public CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                String schemaVersion, List<CheckAnswer> answers) {
            this(firstRecognizedAt, incidentDescription, additionalNotes, schemaVersion, answers, null, null);
        }
    }
    public record CheckAnswer(String itemCode, String answer) {}

    public UpdateIncidentDraftRequest(List<String> applicationTypes,
                                      String incidentDescription,
                                      Long version) {
        this(applicationTypes, incidentDescription, null, null, null, null, null, null, null, version);
    }

    public UpdateIncidentDraftRequest(List<String> applicationTypes, String incidentDescription,
                                      ReliefApplicationFormRequest form, Long version) {
        this(applicationTypes, incidentDescription, form, null, null, null, null, null, null, version);
    }
}
