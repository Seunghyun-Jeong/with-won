package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.transaction.IncidentDamageProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 현재 사건과 비슷한 자율배상 결정 사건 후보를 넓게 추린다(점수와 추리기 규칙은 {@link SimilarScorer}). DB에서 사건의 값을 모으는 일만 한다.
 *
 * <p>비교 대상은 현재 사건이 아닌 사건의 자율배상 신청(COMPENSATION)마다 최신 결정(version_no가 가장 큰 것)이 있고, 그 사건의 태깅 결과와
 * 반영된 요약 결과가 있는 사건이다. AI가 요약 문장으로 후보를 읽으므로 요약 없는 사건은 후보에서 뺀다. 태깅과 수법(사건 분류) 결과 고르기는
 * {@link AnalysisQueryService}가 한다. 수법 결과가 없는 사건은 후보에 남고 수법 점수만 0점이다.
 * 피해액은 사건의 고른 출금 거래(REJECTED 제외) 합이다. 현재 사건은 아직 거래를 확정하기 전일 수 있어 확정 여부로 가르지 않는다.
 *
 * <p>현재 사건의 해당 항목(itemCodes)은 담당자 확정값 우선, 없으면 제안값으로 정하는 규칙이 자율배상 점검 쪽(employee.compensation)에 있어
 * 호출하는 쪽이 넘긴다(integration이 employee를 부르지 않는 방향을 지킨다). 과거 사건은 그 결정의 계산 기록 check_results에서 읽는다
 * ({@link #appliedItemCodes(String)}). 결정 값은 {@link #decision}이 읽고, 아는 값이 아니거나 값이 모자란 결정, 모르는 모양의 계산 기록은
 * 숨기지 않고 대상에서 빼며 로그를 남긴다.
 */
@Service
public class SimilarCaseFinder {

    private static final Logger log = LoggerFactory.getLogger(SimilarCaseFinder.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> ITEM_CODES = CheckItems.ALL.stream().map(CheckItem::code).collect(Collectors.toSet());

    /**
     * 후보 사건 하나. decisionId는 그 사건 자율배상의 최신 결정, taggingVersionId, summaryVersionId, fraudTypeVersionId(없으면 null)는
     * 점수와 AI 입력에 쓴 결과 행이다.
     */
    public record Candidate(long incidentId, String incidentNumber, long decisionId, CaseDecision decision,
            long taggingVersionId, long summaryVersionId, Long fraudTypeVersionId, SimilarScore score) {
    }

    /** 현재 사건의 값과 후보(점수 순서 상위 {@value SimilarScorer#CANDIDATE_SIZE}건 안팎). candidates가 비면 비교할 사건이 없다. */
    public record Ranking(long incidentId, SimilarFacts current, long currentTaggingVersionId, Long currentFraudTypeVersionId,
            List<Candidate> candidates) {
    }

    /** 결정 하나를 읽은 값: 결정 id, 그 사건 번호, 결정 값, 그 결정의 계산 기록에서 읽은 해당 항목 코드 */
    public record DecidedCase(long decisionId, String incidentNumber, CaseDecision decision, Set<String> itemCodes) {
    }

    private final DecisionRepository decisions;
    private final TransactionRepository transactions;
    private final AnalysisQueryService queries;

    public SimilarCaseFinder(DecisionRepository decisions, TransactionRepository transactions, AnalysisQueryService queries) {
        this.decisions = decisions;
        this.transactions = transactions;
        this.queries = queries;
    }

    /** 현재 사건의 태깅 결과가 없으면 비어 있다(오류가 아니라 아직 비교할 수 없는 상태). */
    @Transactional(readOnly = true)
    public Optional<Ranking> rank(long incidentId, Set<String> currentItemCodes) {
        AiAnalysisVersion currentTagging = queries.taggingRows(List.of(incidentId)).get(incidentId);
        if (currentTagging == null) {
            return Optional.empty();
        }
        Map<Long, DecidedCase> decided = new HashMap<>();
        for (Decision d : decisions.findLatestCompensationDecisionsExcluding(incidentId)) {
            decided(d).ifPresent(dc -> decided.put(d.getApplication().getIncident().getId(), dc));
        }
        Map<Long, AiAnalysisVersion> taggings = decided.isEmpty() ? Map.of() : queries.taggingRows(decided.keySet());
        Map<Long, AiAnalysisVersion> summaries = taggings.isEmpty() ? Map.of() : queries.appliedSummaryRows(taggings.keySet());
        List<Long> factIds = new ArrayList<>(summaries.keySet());
        factIds.add(incidentId);
        Map<Long, AiAnalysisVersion> fraudTypes = queries.fraudTypeRows(factIds);
        Map<Long, IncidentDamageProjection> damages = new HashMap<>();
        transactions.sumSelectedOutgoingByIncident(factIds).forEach(p -> damages.put(p.getIncidentId(), p));

        SimilarFacts current = new SimilarFacts(Set.copyOf(currentItemCodes), AnalysisRows.tagCodes(currentTagging.getAnalysisData()),
                fraudType(fraudTypes.get(incidentId)), damage(damages.get(incidentId)));
        Map<Long, Candidate> scored = new HashMap<>();
        for (Long id : summaries.keySet()) {
            DecidedCase dc = decided.get(id);
            AiAnalysisVersion fraudRow = fraudTypes.get(id);
            SimilarFacts other = new SimilarFacts(dc.itemCodes(), AnalysisRows.tagCodes(taggings.get(id).getAnalysisData()),
                    fraudType(fraudRow), damage(damages.get(id)));
            scored.put(id, new Candidate(id, dc.incidentNumber(), dc.decisionId(), dc.decision(),
                    taggings.get(id).getId(), summaries.get(id).getId(), fraudRow == null ? null : fraudRow.getId(),
                    SimilarScorer.score(current, other)));
        }
        List<Candidate> candidates = SimilarScorer.select(scored.values().stream()
                .map(c -> new SimilarScorer.Ranked(c.incidentId(), c.decision().kind() == CaseDecision.Kind.APPROVED, c.score().total()))
                .toList()).stream().map(r -> scored.get(r.incidentId())).toList();
        return Optional.of(new Ranking(incidentId, current, currentTagging.getId(),
                fraudTypes.get(incidentId) == null ? null : fraudTypes.get(incidentId).getId(), candidates));
    }

    /**
     * AI 고르기 작업의 입력(현재 사건과 후보의 결과 버전과 결정, 현재 사건의 해당 항목). 비교할 후보가 없거나 현재 사건의 요약 결과가 없으면
     * 만들 수 없어 예외다. 요약은 담당자가 사건 화면에서 보는 반영된 요약 버전이다(EMP-05와 같은 규칙, AnalysisQueryService.reflection).
     */
    public SimilarInputs inputs(Ranking ranking) {
        if (ranking.candidates().isEmpty()) {
            throw new SimilarCaseUnavailableException("비교할 자율배상 결정 사례가 없습니다.");
        }
        AiAnalysisVersion summary = queries.reflection(ranking.incidentId(), JobType.SUMMARY).applied();
        if (summary == null) {
            throw new SimilarCaseUnavailableException("현재 사건의 요약 결과가 아직 없어 AI 사례 고르기를 만들 수 없습니다.");
        }
        SimilarInput current = new SimilarInput(ranking.incidentId(), ranking.currentTaggingVersionId(), summary.getId(),
                ranking.currentFraudTypeVersionId(), null, null);
        List<SimilarInput> candidates = ranking.candidates().stream()
                .map(c -> new SimilarInput(c.incidentId(), c.taggingVersionId(), c.summaryVersionId(), c.fraudTypeVersionId(),
                        c.decisionId(), c.score().total()))
                .toList();
        return new SimilarInputs(current, ranking.current().itemCodes().stream().sorted().toList(), candidates);
    }

    /** 작업이 돌 때 저장된 결정 id로 결정과 해당 항목을 다시 읽는다. 요청한 뒤 결정 값이 모를 값이 됐으면 예외다. */
    @Transactional(readOnly = true)
    public DecidedCase decidedOf(long decisionId) {
        Decision d = decisions.findById(decisionId).orElseThrow(() -> new IllegalStateException("결정 " + decisionId + "이 없음"));
        return decided(d).orElseThrow(() -> new IllegalStateException("결정 " + decisionId + "의 값을 읽을 수 없음"));
    }

    private static Optional<DecidedCase> decided(Decision d) {
        Optional<CaseDecision> decision = decision(d);
        if (decision.isEmpty()) {
            return Optional.empty();
        }
        // 계산 기록이 없는 반려는 점검 결과가 없어 해당 항목이 빈 집합이다.
        CompensationCalculation calc = d.getCalculation();
        Optional<Set<String>> items = calc == null ? Optional.of(Set.of()) : appliedItemCodes(calc.getCheckResults());
        if (items.isEmpty()) {
            log.warn("결정 {}의 계산 기록 check_results 모양을 몰라 비슷한 사례에서 뺌", d.getId());
            return Optional.empty();
        }
        return Optional.of(new DecidedCase(d.getId(), d.getApplication().getIncident().getIncidentNumber(), decision.get(), items.get()));
    }

    /**
     * 계산 기록 check_results에서 판정이 해당(APPLIES)인 항목 코드를 읽는다. 저장 모양이 둘이다. 시드(PastCaseSeeder.checkResults)는
     * {"lines":[{"itemCode","txId","status",...}]}이고, 팀원 계산 화면(CompensationCalculationService)은 {"EX_CARD-22001":"NOT_APPLIES",...}
     * (키는 targetId, 거래 항목은 코드 뒤에 -거래 id)다. 거래 항목은 거래 하나라도 해당이면 코드가 들어간다.
     * 모르는 모양(JSON이 아님, 점검 항목 목록에 없는 코드, 문자열이 아닌 상태)이면 비어 있어 호출하는 쪽이 그 사건을 뺀다.
     */
    static Optional<Set<String>> appliedItemCodes(String checkResults) {
        JsonNode root;
        try {
            root = JSON.readTree(checkResults);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        if (!root.isObject()) {
            return Optional.empty();
        }
        Set<String> applied = new HashSet<>();
        if (root.has("lines")) {
            if (!root.path("lines").isArray()) {
                return Optional.empty();
            }
            for (JsonNode line : root.path("lines")) {
                if (!read(line.path("itemCode").stringValue(), line.path("status"), applied)) {
                    return Optional.empty();
                }
            }
            return Optional.of(applied);
        }
        for (Map.Entry<String, JsonNode> entry : root.properties()) {
            if (!read(entry.getKey().split("-", 2)[0], entry.getValue(), applied)) {
                return Optional.empty();
            }
        }
        return Optional.of(applied);
    }

    private static boolean read(String itemCode, JsonNode status, Set<String> applied) {
        if (itemCode == null || !ITEM_CODES.contains(itemCode) || !status.isString()) {
            return false;
        }
        if ("APPLIES".equals(status.stringValue())) {
            applied.add(itemCode);
        }
        return true;
    }

    private static FraudType fraudType(AiAnalysisVersion row) {
        return row == null ? null : AnalysisRows.fraudType(row.getAnalysisData()).fraudType();
    }

    private static BigDecimal damage(IncidentDamageProjection damage) {
        return damage == null ? BigDecimal.ZERO : damage.getTotalAmount();
    }

    /**
     * 승인이면 계산 기록의 rate(%)와 배상금, 반려이면 계산 기록 calculation_data의 rejectKind를 읽는다. 반려 사건의 rate 0은 비율이 아니라 읽지 않는다.
     * 팀원 반려는 계산 기록이 없거나 rejectKind가 없을 수 있어 그때는 종류 없이 반려로 둔다. 승인인데 계산 기록이 없거나 모를 결정 값은 대상에서 뺀다.
     */
    private static Optional<CaseDecision> decision(Decision d) {
        String type = d.getDecisionType();
        CompensationCalculation calc = d.getCalculation();
        if (Decision.TYPE_APPROVE.equals(type)) {
            if (calc == null) {
                log.warn("승인 결정 {}에 계산 기록이 없어 비슷한 사례에서 뺌", d.getId());
                return Optional.empty();
            }
            return Optional.of(new CaseDecision(CaseDecision.Kind.APPROVED, calc.getRate(), calc.getCompensationAmount(), null));
        }
        if (Decision.TYPE_REJECT.equals(type)) {
            return Optional.of(new CaseDecision(CaseDecision.Kind.REJECTED, null, null, rejectKind(d, calc)));
        }
        log.warn("결정 {}의 값 {}을 몰라 비슷한 사례에서 뺌", d.getId(), type);
        return Optional.empty();
    }

    private static CaseDecision.RejectKind rejectKind(Decision d, CompensationCalculation calc) {
        if (calc == null) {
            return null;
        }
        JsonNode kind = JSON.readTree(calc.getCalculationData()).path("rejectKind");
        if (!kind.isString()) {
            return null;
        }
        try {
            return CaseDecision.RejectKind.valueOf(kind.stringValue());
        } catch (IllegalArgumentException e) {
            log.warn("반려 결정 {}의 rejectKind {}을 몰라 종류 없이 둠", d.getId(), kind.stringValue());
            return null;
        }
    }
}
