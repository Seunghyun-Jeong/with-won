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
        Boolean keepAsSavedDraft,
        @NotNull Long version
) {

    public record CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                   String schemaVersion, List<CheckAnswer> answers,
                                   Map<String, String> questionnaire, List<Transfer> evidenceTransfers,
                                   Boolean unauthorizedTransferConfirmed, String occurrenceDate, PoliceReport policeReport) {
        public CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                String schemaVersion, List<CheckAnswer> answers, Map<String, String> questionnaire,
                                List<Transfer> evidenceTransfers) {
            this(firstRecognizedAt, incidentDescription, additionalNotes, schemaVersion, answers, questionnaire, evidenceTransfers, null, null, null);
        }

        public CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                String schemaVersion, List<CheckAnswer> answers) {
            this(firstRecognizedAt, incidentDescription, additionalNotes, schemaVersion, answers, null, null, null, null, null);
        }

        public CompensationForm(String firstRecognizedAt, String incidentDescription, String additionalNotes,
                                String schemaVersion, List<CheckAnswer> answers, Map<String, String> questionnaire) {
            this(firstRecognizedAt, incidentDescription, additionalNotes, schemaVersion, answers, questionnaire, null, null, null, null);
        }
    }
    public record PoliceReport(String agency, String reportDate, String reportNumber) {}
    public record CheckAnswer(String itemCode, String answer) {}

    public UpdateIncidentDraftRequest(List<String> applicationTypes, String incidentDescription,
                                      ReliefApplicationFormRequest form, String transactionSelectionMode,
                                      List<Long> transactionIds, List<Long> compensationTransactionIds,
                                      CompensationForm compensationForm, Map<String, Object> customerDraft,
                                      Long refundAccountSourceVersionId, Long version) {
        this(applicationTypes, incidentDescription, form, transactionSelectionMode, transactionIds,
                compensationTransactionIds, compensationForm, customerDraft, refundAccountSourceVersionId, null, version);
    }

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
