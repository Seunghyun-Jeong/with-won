package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.transaction.IncidentDamageProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 현재 사건과 비슷한 자율배상 결정 사건을 찾아 점수 순으로 준다(점수 규칙은 {@link SimilarScorer}). DB에서 사건의 값을 모으는 일만 한다.
 *
 * <p>비교 대상은 현재 사건이 아닌 사건의 자율배상 신청(COMPENSATION)마다 최신 결정(version_no가 가장 큰 것)이 있고, 그 사건의 태깅 결과가 있는 사건이다.
 * 태깅 결과 고르기는 서류 점검과 같은 규칙으로 {@link AnalysisQueryService#taggingRows}가 한다. 태깅 결과가 없는 사건은 빠진다.
 * 피해액과 건수는 사건의 고른 출금 거래(REJECTED 제외)로 센다. 현재 사건은 아직 거래를 확정하기 전일 수 있어 확정 여부로 가르지 않는다.
 *
 * <p>결정 값은 {@link #decision}이 읽고, 아는 값이 아니거나 값이 모자란 결정은 숨기지 않고 대상에서 빼며 로그를 남긴다.
 * 정렬은 점수 내림차순, 같으면 사건 id 오름차순이다.
 */
@Service
public class SimilarCaseFinder {

    private static final Logger log = LoggerFactory.getLogger(SimilarCaseFinder.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 화면에 주는 사례 수 */
    public static final int LIST_SIZE = 5;
    /** AI 비교 설명에 넣는 사례 수. 목록의 앞쪽이다. */
    public static final int EXPLAIN_SIZE = 3;

    // 백엔드가 쓰는 결정 값은 Decision 상수(APPROVE, REJECT)이고, 과거 사건 시드는 APPROVED, REJECTED를 넣는다.
    // 시드 값을 APPROVE, REJECT로 고치면 아래 두 상수와 매핑의 시드 값 쪽을 지운다.
    private static final String SEED_APPROVED = "APPROVED";
    private static final String SEED_REJECTED = "REJECTED";

    /** 비교한 사건 하나. decisionId는 그 사건 자율배상의 최신 결정, taggingVersionId는 점수에 쓴 태깅 결과 행이다. */
    public record Candidate(long incidentId, String incidentNumber, long decisionId, CaseDecision decision,
            long taggingVersionId, SimilarScore score) {
    }

    /** 현재 사건의 값과 점수 순서의 상위 {@value #LIST_SIZE}건. candidates가 비면 비교할 사건이 없다. */
    public record Ranking(long incidentId, SimilarFacts current, long currentTaggingVersionId, List<Candidate> candidates) {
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
    public Optional<Ranking> rank(long incidentId) {
        AiAnalysisVersion currentTagging = queries.taggingRows(List.of(incidentId)).get(incidentId);
        if (currentTagging == null) {
            return Optional.empty();
        }
        Map<Long, DecidedCase> decided = new HashMap<>();
        for (Decision d : decisions.findLatestCompensationDecisionsExcluding(incidentId)) {
            decision(d).ifPresent(cd -> decided.put(d.getApplication().getIncident().getId(), new DecidedCase(d, cd)));
        }
        Map<Long, AiAnalysisVersion> taggings = decided.isEmpty() ? Map.of() : queries.taggingRows(decided.keySet());
        List<Long> factIds = new ArrayList<>(taggings.keySet());
        factIds.add(incidentId);
        Map<Long, IncidentDamageProjection> damages = new HashMap<>();
        transactions.sumSelectedOutgoingByIncident(factIds).forEach(p -> damages.put(p.getIncidentId(), p));

        SimilarFacts current = facts(currentTagging, damages.get(incidentId));
        List<Candidate> candidates = taggings.entrySet().stream().map(e -> {
            DecidedCase d = decided.get(e.getKey());
            SimilarScore score = SimilarScorer.score(current, facts(e.getValue(), damages.get(e.getKey())));
            return new Candidate(e.getKey(), d.decision().getApplication().getIncident().getIncidentNumber(),
                    d.decision().getId(), d.caseDecision(), e.getValue().getId(), score);
        }).sorted(Comparator.comparingInt((Candidate c) -> c.score().total()).reversed()
                .thenComparingLong(Candidate::incidentId)).limit(LIST_SIZE).toList();
        return Optional.of(new Ranking(incidentId, current, currentTagging.getId(), candidates));
    }

    /**
     * 비교 설명 작업의 입력(현재 사건과 상위 {@value #EXPLAIN_SIZE}건의 결과 버전과 결정). 비교할 사례가 없거나 요약 결과가 없는 사건이 있으면
     * 설명을 만들 수 없어 예외다. 요약은 담당자가 사건 화면에서 보는 반영된 요약 버전이다(EMP-05와 같은 규칙, AnalysisQueryService.reflection).
     */
    public SimilarInputs inputs(Ranking ranking) {
        if (ranking.candidates().isEmpty()) {
            throw new SimilarCaseUnavailableException("비교할 자율배상 결정 사례가 없습니다.");
        }
        SimilarInput current = new SimilarInput(ranking.incidentId(), ranking.currentTaggingVersionId(),
                summaryVersionId(ranking.incidentId(), "현재 사건"), null);
        List<SimilarInput> cases = ranking.candidates().stream().limit(EXPLAIN_SIZE)
                .map(c -> new SimilarInput(c.incidentId(), c.taggingVersionId(),
                        summaryVersionId(c.incidentId(), "사건 " + c.incidentNumber()), c.decisionId()))
                .toList();
        return new SimilarInputs(current, cases);
    }

    /** 작업이 돌 때 저장된 결정 id로 결정을 다시 읽는다. 요청한 뒤 결정 값이 모를 값이 됐으면 예외다. */
    @Transactional(readOnly = true)
    public CaseDecision decisionOf(long decisionId) {
        Decision d = decisions.findById(decisionId).orElseThrow(() -> new IllegalStateException("결정 " + decisionId + "이 없음"));
        return decision(d).orElseThrow(() -> new IllegalStateException("결정 " + decisionId + "의 값을 읽을 수 없음"));
    }

    private long summaryVersionId(long incidentId, String label) {
        AiAnalysisVersion summary = queries.reflection(incidentId, JobType.SUMMARY).applied();
        if (summary == null) {
            throw new SimilarCaseUnavailableException(label + "의 요약 결과가 아직 없어 AI 비교 설명을 만들 수 없습니다.");
        }
        return summary.getId();
    }

    private record DecidedCase(Decision decision, CaseDecision caseDecision) {
    }

    private static SimilarFacts facts(AiAnalysisVersion tagging, IncidentDamageProjection damage) {
        return new SimilarFacts(AnalysisRows.tagCodes(tagging.getAnalysisData()),
                damage == null ? BigDecimal.ZERO : damage.getTotalAmount(),
                damage == null ? 0 : damage.getTransactionCount().intValue());
    }

    /**
     * 승인이면 계산 기록의 rate(%)와 배상금, 반려이면 계산 기록 calculation_data의 rejectKind를 읽는다. 반려 사건의 rate 0은 비율이 아니라 읽지 않는다.
     * 팀원 반려는 계산 기록이 없거나 rejectKind가 없을 수 있어 그때는 종류 없이 반려로 둔다. 승인인데 계산 기록이 없거나 모를 결정 값은 대상에서 뺀다.
     */
    private static Optional<CaseDecision> decision(Decision d) {
        String type = d.getDecisionType();
        CompensationCalculation calc = d.getCalculation();
        if (Decision.TYPE_APPROVE.equals(type) || SEED_APPROVED.equals(type)) {
            if (calc == null) {
                log.warn("승인 결정 {}에 계산 기록이 없어 비슷한 사례에서 뺌", d.getId());
                return Optional.empty();
            }
            return Optional.of(new CaseDecision(CaseDecision.Kind.APPROVED, calc.getRate(), calc.getCompensationAmount(), null));
        }
        if (Decision.TYPE_REJECT.equals(type) || SEED_REJECTED.equals(type)) {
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
