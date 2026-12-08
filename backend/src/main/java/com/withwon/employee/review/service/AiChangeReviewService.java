package com.withwon.employee.review.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.employee.review.controller.AiChangePayload;
import com.withwon.integration.ai.dto.IncidentAnalysis.Change;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.ResultVersion;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 재분석 변경안 승인과 무시(직원-23, EMP-09 AI_CHANGE). 변경안은 TIMELINE이나 SUMMARY 결과 버전 하나이고 changeId가 그 분석 결과 버전 id이다.
 * 승인한 버전만 반영된다(반영 규칙은 AnalysisQueryService). 결정(누가, 언제, 사유, "전" 버전)은 그 분석 결과 행의 review 컬럼에 남기므로
 * application_reviews 행은 만들지 않는다. 승인과 무시는 대기 중인 변경안에만 할 수 있다.
 */
@Service
public class AiChangeReviewService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public enum Action {
        APPROVE, DISMISS
    }

    private final AnalysisQueryService queries;

    public AiChangeReviewService(AnalysisQueryService queries) {
        this.queries = queries;
    }

    public ReviewResult review(long employeeId, long incidentId, String action, AiChangePayload payload, String reason) {
        Action decision = ReviewInput.action(Action.class, action);
        ResultVersion target = queries.resultVersion(incidentId, payload.changeId());
        Change change = queries.reflection(incidentId, target.type()).pending().stream()
                .filter(c -> c.version().getId().equals(target.version().getId())).findFirst()
                .orElseThrow(() -> new ReviewStateConflictException("대기 중인 변경안이 아닙니다: " + payload.changeId()));

        String status = decision == Action.APPROVE ? AiAnalysisVersion.REVIEW_APPROVED : AiAnalysisVersion.REVIEW_DISMISSED;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("decision", decision.name());
        data.put("reason", reason);
        data.put("beforeAnalysisVersionId", change.beforeVersionId());
        target.version().review(status, employeeId, JSON.writeValueAsString(data), LocalDateTime.now());
        return new ReviewResult(String.valueOf(payload.changeId()), status);
    }
}
