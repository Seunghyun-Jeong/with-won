package com.withwon.employee.incident.dto;

import com.withwon.domain.supplement.SupplementResponse;

import java.time.LocalDateTime;
import java.util.List;

public record SupplementCustomerReplyResponse(
        Long responseId,
        String message,
        LocalDateTime submittedAt,
        List<SupplementEvidenceFileResponse> evidenceFiles
) {

    public static SupplementCustomerReplyResponse from(SupplementResponse response,
                                                       List<SupplementEvidenceFileResponse> evidenceFiles) {
        return new SupplementCustomerReplyResponse(
                response.getId(), response.getMessage(), response.getSubmittedAt(), evidenceFiles);
    }
}
