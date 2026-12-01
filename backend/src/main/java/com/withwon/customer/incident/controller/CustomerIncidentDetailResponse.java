package com.withwon.customer.incident.controller;

import com.withwon.customer.intake.controller.CreatedApplicationResponse;
import com.withwon.domain.incident.Incident;

import java.time.LocalDateTime;
import java.util.List;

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
        List<CustomerIncidentConsentResponse> consents,
        List<CustomerIncidentSupplementResponse> supplementRequests,
        List<CustomerIncidentAmendmentResponse> amendmentRequests,
        List<CustomerIncidentRefundResponse> refundResults,
        List<CustomerIncidentEvidenceResponse> evidenceFiles,
        List<CustomerIncidentTransactionResponse> incidentTransactions,
        List<CustomerIncidentFormVersionResponse> applicationFormVersions,
        Long confirmedFormVersionId
) {

    public static CustomerIncidentDetailResponse from(Incident incident,
                                                      List<CreatedApplicationResponse> applications,
                                                      List<CustomerIncidentConsentResponse> consents,
                                                      List<CustomerIncidentSupplementResponse> supplementRequests,
                                                      List<CustomerIncidentAmendmentResponse> amendmentRequests,
                                                      List<CustomerIncidentRefundResponse> refundResults,
                                                      List<CustomerIncidentEvidenceResponse> evidenceFiles,
                                                      List<CustomerIncidentTransactionResponse> incidentTransactions,
                                                      List<CustomerIncidentFormVersionResponse> applicationFormVersions) {
        Long confirmedFormVersionId = applicationFormVersions.stream()
                .filter(version -> "CONFIRMED".equals(version.versionType()))
                .max(java.util.Comparator.comparing(
                        CustomerIncidentFormVersionResponse::versionNo,
                        java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())))
                .map(CustomerIncidentFormVersionResponse::formVersionId)
                .orElse(null);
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
                consents,
                supplementRequests,
                amendmentRequests,
                refundResults,
                evidenceFiles,
                incidentTransactions,
                applicationFormVersions,
                confirmedFormVersionId);
    }
}
