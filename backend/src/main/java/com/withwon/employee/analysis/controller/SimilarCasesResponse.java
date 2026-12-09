package com.withwon.employee.analysis.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.incident.FraudType;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import com.withwon.integration.ai.dto.StoredSimilarPick;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.PersonalInfoMask;
import com.withwon.integration.ai.service.SimilarCaseFinder;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 비슷한 사례 조회 응답(시트 API명세서에 행 없음). 점수는 코드가 낸 값이고 decision은 추천이 아니라 참고 사례의 결정이다(결정은 담당자가 한다).
 * status가 NO_TAGGING이면 현재 사건의 태깅 결과가 아직 없어 current, cases, explanation은 null이거나 비어 있다.
 * usesSuggestion은 현재 사건의 해당 항목에 담당자가 확정하지 않은 제안값이 들어갔다는 뜻이다(점검 결과 확정 전).
 */
public record SimilarCasesResponse(Status status, Current current, List<Case> cases, Explanation explanation,
                                   String explainBlockedReason, boolean usesSuggestion) {

    public enum Status { READY, NO_TAGGING }

    public record Tag(String code, String name) {
    }

    /** 수법. 사건 분류 결과가 없으면 현재 사건의 fraudType이 null이다. */
    public record Fraud(FraudType code, String name) {
    }

    public record Current(String incidentNumber, List<Tag> tags, List<Tag> items, Fraud fraudType, BigDecimal damageAmount) {
    }

    public record Decision(CaseDecision.Kind kind, BigDecimal rate, BigDecimal amount, CaseDecision.RejectKind rejectKind) {
    }

    public record CodeScore(int score, List<Tag> common, List<Tag> onlyCurrent, List<Tag> onlyOther) {
    }

    public record FraudScore(int score, Fraud current, Fraud other) {
    }

    public record DamageScore(int score, BigDecimal current, BigDecimal other) {
    }

    /** caseNo는 후보 순서(1부터)이고 AI 고르기 결과의 사례 번호와 같은 입력일 때 같다. */
    public record Case(int caseNo, long incidentId, String incidentNumber, Decision decision, int score, CodeScore items,
                       CodeScore tag, FraudScore fraud, DamageScore damage) {
    }

    /** 고른 사례. 결정은 저장하지 않고 응답 때 DB에서 읽는다. reason과 differences는 저장된 finding JSON 그대로이고 모양의 주인은 AnalysisRows.similarData다. */
    public record Pick(int caseNo, long incidentId, String incidentNumber, boolean contrast, Decision decision,
                       @JsonRawValue String reason, @JsonRawValue String differences) {
    }

    /** picks는 작업이 DONE일 때만 있다(result가 null이 아닐 때). */
    public record Explanation(long jobId, JobStatus status, String failureReason, boolean outdated, Result result) {
    }

    public record Result(long analysisVersionId, List<Pick> picks) {
    }

    public static SimilarCasesResponse noTagging() {
        return new SimilarCasesResponse(Status.NO_TAGGING, null, List.of(), null, null, false);
    }

    public static SimilarCasesResponse ready(SimilarCaseFinder.Ranking ranking, String incidentNumber, boolean usesSuggestion,
            Explanation explanation, String explainBlockedReason) {
        List<SimilarCaseFinder.Candidate> candidates = ranking.candidates();
        return new SimilarCasesResponse(Status.READY, current(ranking.current(), incidentNumber),
                IntStream.range(0, candidates.size()).mapToObj(i -> caseOf(i + 1, candidates.get(i))).toList(),
                explanation, explainBlockedReason, usesSuggestion);
    }

    /** picks는 작업이 끝나지 않았으면 null이다. */
    public static Explanation explanation(AnalysisQueryService.SimilarExplained explained, boolean outdated, List<Pick> picks) {
        AiJob job = explained.job();
        return new Explanation(job.getId(), job.getStatus(), JobError.reasonOf(job.getErrorCode()), outdated,
                explained.version() == null ? null : new Result(explained.version().getId(), picks));
    }

    public static Pick pick(StoredSimilarPick pick, SimilarCaseFinder.DecidedCase decided) {
        CaseDecision d = decided.decision();
        return new Pick(pick.caseNo(), pick.incidentId(), decided.incidentNumber(), pick.contrast(),
                new Decision(d.kind(), d.rate(), d.amount(), d.rejectKind()), PersonalInfoMask.maskJson(pick.reason()),
                PersonalInfoMask.maskJson(pick.differences()));
    }

    private static Current current(SimilarFacts facts, String incidentNumber) {
        return new Current(incidentNumber, tags(facts.tagCodes().stream().sorted().toList()),
                tags(facts.itemCodes().stream().sorted().toList()), fraud(facts.fraudType()), facts.damage());
    }

    private static Case caseOf(int caseNo, SimilarCaseFinder.Candidate c) {
        SimilarScore s = c.score();
        CaseDecision d = c.decision();
        return new Case(caseNo, c.incidentId(), c.incidentNumber(), new Decision(d.kind(), d.rate(), d.amount(), d.rejectKind()),
                s.total(), codeScore(s.items()), codeScore(s.tag()),
                new FraudScore(s.fraud().score(), fraud(s.fraud().current()), fraud(s.fraud().other())),
                new DamageScore(s.damage().score(), s.damage().current(), s.damage().other()));
    }

    private static CodeScore codeScore(SimilarScore.CodeSet set) {
        return new CodeScore(set.score(), tags(set.common()), tags(set.onlyCurrent()), tags(set.onlyOther()));
    }

    private static Fraud fraud(FraudType type) {
        return type == null ? null : new Fraud(type, type.label());
    }

    private static List<Tag> tags(List<String> codes) {
        return codes.stream().map(code -> new Tag(code, CheckItems.nameOf(code))).toList();
    }
}
