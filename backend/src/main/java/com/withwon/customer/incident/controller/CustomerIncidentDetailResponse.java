package com.withwon.customer.incident.controller;

import com.withwon.customer.intake.controller.CreatedApplicationResponse;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record CustomerIncidentDetailResponse(
        Long incidentId,
        String incidentNumber,
        CustomerProfileResponse customerProfile,
        String incidentStatus,
        String incidentDescription,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime submittedAt,
        LocalDateTime closedAt,
        List<CreatedApplicationResponse> applications,
        Map<String, String> applicationStatuses,
        List<CustomerIncidentConsentResponse> consents,
        List<CustomerIncidentSupplementResponse> supplementRequests,
        List<CustomerIncidentAmendmentResponse> amendmentRequests,
        List<CustomerIncidentRefundResponse> refundResults,
        List<CustomerIncidentResultResponse> results,
        List<CustomerIncidentEvidenceResponse> evidenceFiles,
        List<CustomerIncidentDocumentChecklistItem> documentChecklist,
        CustomerIncidentProgress progress,
        List<CustomerIncidentTransactionResponse> incidentTransactions,
        List<CustomerIncidentFormVersionResponse> applicationFormVersions,
        Long confirmedFormVersionId
) {

    private static final List<DocumentType> REQUIRED_CUSTOMER_DOCUMENT_TYPES = List.of(
            DocumentType.RELIEF_APPLICATION,
            DocumentType.ID_CARD,
            DocumentType.INCIDENT_CONFIRMATION,
            DocumentType.TRANSFER_HISTORY,
            DocumentType.PRIVACY_CONSENT);

    public static CustomerIncidentDetailResponse from(Incident incident,
                                                      List<CreatedApplicationResponse> applications,
                                                      Map<String, String> applicationStatuses,
                                                      List<CustomerIncidentConsentResponse> consents,
                                                      List<CustomerIncidentSupplementResponse> supplementRequests,
                                                      List<CustomerIncidentAmendmentResponse> amendmentRequests,
                                                      List<CustomerIncidentRefundResponse> refundResults,
                                                      List<CustomerIncidentResultResponse> results,
                                                      List<CustomerIncidentEvidenceResponse> evidenceFiles,
                                                      List<CustomerIncidentTransactionResponse> incidentTransactions,
                                                      List<CustomerIncidentFormVersionResponse> applicationFormVersions) {
        Long confirmedFormVersionId = applicationFormVersions.stream()
                .filter(version -> "CONFIRMED".equals(version.versionType()))
                .max(java.util.Comparator.comparing(
                        version -> version.versionNo(),
                        java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())))
                .map(version -> version.formVersionId())
                .orElse(null);
        Set<String> submittedDocumentTypes = evidenceFiles.stream()
                .map(item -> item.documentType())
                .collect(java.util.stream.Collectors.toSet());
        boolean electronicConsent = consents.stream().anyMatch(item -> CustomerConsentPolicy.PRIVACY.equals(item.consentType()));
        List<CustomerIncidentDocumentChecklistItem> documentChecklist =
                REQUIRED_CUSTOMER_DOCUMENT_TYPES.stream()
                        .map(documentType -> new CustomerIncidentDocumentChecklistItem(
                                documentType.name(), !electronicConsent || documentType != DocumentType.TRANSFER_HISTORY,
                                submittedDocumentTypes.contains(documentType.name())
                                        || (electronicConsent && documentType == DocumentType.PRIVACY_CONSENT)))
                        .toList();
        int totalRequiredDocuments = (int) documentChecklist.stream()
                .filter(item -> item.required())
                .count();
        int completedRequiredDocuments = (int) documentChecklist.stream()
                .filter(item -> item.required() && item.submitted())
                .count();
        int progressPercent = totalRequiredDocuments == 0
                ? 100
                : completedRequiredDocuments * 100 / totalRequiredDocuments;
        CustomerIncidentProgress progress = new CustomerIncidentProgress(
                completedRequiredDocuments, totalRequiredDocuments, progressPercent);
        return new CustomerIncidentDetailResponse(
                incident.getId(),
                incident.getIncidentNumber(),
                CustomerProfileResponse.from(incident.getCustomer()),
                incident.getStatus(),
                incident.getDescription(),
                incident.getVersion(),
                incident.getCreatedAt(),
                incident.getSubmittedAt(),
                incident.getClosedAt(),
                applications,
                applicationStatuses,
                consents,
                supplementRequests,
                amendmentRequests,
                refundResults,
                results,
                evidenceFiles,
                documentChecklist,
                progress,
                incidentTransactions,
                applicationFormVersions,
                confirmedFormVersionId);
    }

    public record CustomerIncidentDocumentChecklistItem(
            String documentType,
            boolean required,
            boolean submitted
    ) {
    }

    public record CustomerIncidentProgress(
            int completed,
            int total,
            int percent
    ) {
    }
}
