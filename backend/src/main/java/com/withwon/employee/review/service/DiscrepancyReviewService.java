package com.withwon.employee.review.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.AnalysisVersionNotFoundException;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewHistory.Entry;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewStateConflictException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.review.ReviewType;
import com.withwon.employee.review.controller.DiscrepancyPayload;
import com.withwon.integration.ai.dto.SummaryCheck;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.ResultVersion;
import com.withwon.integration.ai.service.EvidenceRefService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 불일치 값과 근거를 비교해 담당자가 확정값과 사유를 저장한다(직원-26, EMP-09 DISCREPANCY). AI가 사실을 자동 확정하지 않는다.
 * 불일치는 요약 결과(SUMMARY)의 확인 필요 항목(checks[]) 하나이고 discrepancyId는 "{요약 결과 버전 id}-{checks 인덱스(0부터)}"이다.
 * 확정은 반영된 요약 결과의 항목에만 한다. AI 결과(analysis_data)는 고치지 않고 확정 이력을 application_reviews 행으로 쌓는다
 * (AI 값, 이전 확정값, 새 확정값, 근거, 사유). 조회(EMP-05 discrepancies[])용 view도 이 이력을 읽으므로 review_data 키의 주인이 이 클래스다.
 */
@Service
public class DiscrepancyReviewService {

    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final String STATUS_OPEN = "OPEN";

    public enum Action {
        RESOLVE
    }

    /** 불일치 조회 한 건. 확정하지 않았으면 reviewStatus가 OPEN이고 확정 필드는 null이다. aiEvidence는 근거 JSON 배열 그대로이다. */
    public record Discrepancy(String discrepancyId, String aiValue, String aiStatus, String aiEvidence, String reviewStatus,
            String confirmedValue, String reason, Long resolvedBy, LocalDateTime resolvedAt) {
    }

    private final AnalysisQueryService queries;
    private final EvidenceRefService evidenceRefs;
    private final ReviewHistory history;

    public DiscrepancyReviewService(AnalysisQueryService queries, EvidenceRefService evidenceRefs, ReviewHistory history) {
        this.queries = queries;
        this.evidenceRefs = evidenceRefs;
        this.history = history;
    }

    public ReviewResult review(long employeeId, long incidentId, String action, DiscrepancyPayload payload, String reason) {
        ReviewInput.action(Action.class, action);
        ReviewInput.requireReason(reason);
        String discrepancyId = payload.discrepancyId();
        int dash = discrepancyId.lastIndexOf('-');
        long versionId;
        int index;
        try {
            versionId = Long.parseLong(discrepancyId.substring(0, dash));
            index = Integer.parseInt(discrepancyId.substring(dash + 1));
        } catch (RuntimeException e) {
            throw new ReviewRequestInvalidException("불일치 id 모양이 틀렸습니다(예: 12-0): " + discrepancyId);
        }
        if (versionId < 0 || index < 0) {
            throw new ReviewRequestInvalidException("불일치 id 모양이 틀렸습니다(예: 12-0): " + discrepancyId);
        }

        ResultVersion target = queries.resultVersion(incidentId, versionId);
        if (target.type() != JobType.SUMMARY) {
            throw new AnalysisVersionNotFoundException(versionId);
        }
        List<SummaryCheck> checks = queries.checks(target.version());
        if (index >= checks.size()) {
            throw new ReviewTargetNotFoundException("확인 필요 항목이 없습니다: " + discrepancyId);
        }
        if (!queries.reflection(incidentId, JobType.SUMMARY).applied().getId().equals(versionId)) {
            throw new ReviewStateConflictException("반영된 요약 결과의 항목이 아닙니다: " + discrepancyId);
        }

        String reviewType = ReviewType.DISCREPANCY.name();
        Entry previous = history.latest(incidentId, reviewType, discrepancyId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("aiValue", checks.get(index).displayText());
        data.put("previousValue", previous == null ? null : previous.data().path("confirmedValue").stringValue());
        data.put("confirmedValue", payload.confirmedValue());
        data.put("evidence", evidenceRefs.confirm(incidentId, payload.evidenceReferences()));
        history.record(incidentId, employeeId, reviewType, STATUS_RESOLVED, reason, discrepancyId, data, previous);
        return new ReviewResult(discrepancyId, STATUS_RESOLVED);
    }

    /** 보여 주는 요약 결과의 확인 필요 항목마다 AI 값과 가장 최근 확정을 붙인다(EMP-05 discrepancies[]). */
    public List<Discrepancy> view(long incidentId, AiAnalysisVersion summary) {
        Map<String, Entry> resolved = history.latestByTarget(incidentId, ReviewType.DISCREPANCY.name());
        List<SummaryCheck> checks = queries.checks(summary);
        List<Discrepancy> view = new ArrayList<>();
        for (int i = 0; i < checks.size(); i++) {
            String id = summary.getId() + "-" + i;
            SummaryCheck check = checks.get(i);
            Entry entry = resolved.get(id);
            view.add(entry == null
                    ? new Discrepancy(id, check.displayText(), check.status(), check.evidence(), STATUS_OPEN, null, null, null, null)
                    : new Discrepancy(id, check.displayText(), check.status(), check.evidence(), STATUS_RESOLVED,
                            entry.data().path("confirmedValue").stringValue(), entry.row().getNote(),
                            entry.row().getEmployeeId(), entry.row().getConfirmedAt()));
        }
        return view;
    }
}
