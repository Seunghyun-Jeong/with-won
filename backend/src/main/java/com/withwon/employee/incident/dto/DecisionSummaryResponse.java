package com.withwon.employee.incident.dto;

import com.withwon.domain.decision.Decision;

import java.time.LocalDateTime;

public record DecisionSummaryResponse(
        Long decisionId,
        Long applicationId,
        int versionNo,
        String decisionType,
        String noticeText,
        String reason,
        Long amount,
        LocalDateTime decidedAt,
        Long previousDecisionId
) {

    // decisions.amount는 scale 0이라 소수가 있으면 longValueExact가 바로 실패한다.
    public static DecisionSummaryResponse from(Decision decision) {
        return new DecisionSummaryResponse(
                decision.getId(), decision.getApplication().getId(), decision.getVersionNo(),
                decision.getDecisionType(), decision.getNoticeText(), decision.getReason(),
                decision.getAmount() == null ? null : decision.getAmount().longValueExact(),
                decision.getDecidedAt(), decision.getPreviousDecisionId());
    }
}
