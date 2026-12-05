package com.withwon.employee.analysis.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.SimilarCaseFinder;
import java.math.BigDecimal;
import java.util.List;

/**
 * 비슷한 사례 조회 응답(시트 API명세서에 행 없음). 점수는 코드가 낸 값이고 decision은 추천이 아니라 참고 사례의 결정이다.
 * status가 NO_TAGGING이면 현재 사건의 태깅 결과가 아직 없어 current, cases, explanation은 null이거나 비어 있다.
 */
public record SimilarCasesResponse(Status status, Current current, List<Case> cases, Explanation explanation,
                                   String explainBlockedReason) {

    public enum Status { READY, NO_TAGGING }

    public record Tag(String code, String name) {
    }

    public record Current(String incidentNumber, List<Tag> tags, BigDecimal damageAmount, int transactionCount) {
    }

    public record Decision(CaseDecision.Kind kind, BigDecimal rate, BigDecimal amount, CaseDecision.RejectKind rejectKind) {
    }

    public record TagScore(int score, List<Tag> common, List<Tag> onlyCurrent, List<Tag> onlyOther) {
    }

    public record DamageScore(int score, BigDecimal current, BigDecimal other) {
    }

    public record CountScore(int score, int current, int other) {
    }

    public record Case(long incidentId, String incidentNumber, Decision decision, int score, TagScore tag, DamageScore damage,
                       CountScore count) {
    }

    /** result는 작업이 DONE일 때만 있다. data는 저장된 결과 JSON 그대로이고 모양의 주인은 AnalysisRows.similarData다. */
    public record Explanation(long jobId, JobStatus status, String failureReason, boolean outdated, Result result) {
    }

    public record Result(long analysisVersionId, @JsonRawValue String data) {
    }

    public static SimilarCasesResponse noTagging() {
        return new SimilarCasesResponse(Status.NO_TAGGING, null, List.of(), null, null);
    }

    public static SimilarCasesResponse ready(SimilarCaseFinder.Ranking ranking, String incidentNumber, Explanation explanation,
            String explainBlockedReason) {
        return new SimilarCasesResponse(Status.READY, current(ranking.current(), incidentNumber),
                ranking.candidates().stream().map(SimilarCasesResponse::caseOf).toList(), explanation, explainBlockedReason);
    }

    public static Explanation explanation(AnalysisQueryService.SimilarExplained explained, boolean outdated) {
        AiJob job = explained.job();
        return new Explanation(job.getId(), job.getStatus(), JobError.reasonOf(job.getErrorCode()), outdated,
                explained.version() == null ? null
                        : new Result(explained.version().getId(), explained.version().getAnalysisData()));
    }

    private static Current current(SimilarFacts facts, String incidentNumber) {
        return new Current(incidentNumber, tags(facts.tagCodes().stream().sorted().toList()), facts.damage(), facts.txCount());
    }

    private static Case caseOf(SimilarCaseFinder.Candidate c) {
        SimilarScore s = c.score();
        CaseDecision d = c.decision();
        return new Case(c.incidentId(), c.incidentNumber(), new Decision(d.kind(), d.rate(), d.amount(), d.rejectKind()),
                s.total(),
                new TagScore(s.tag().score(), tags(s.tag().common()), tags(s.tag().onlyCurrent()), tags(s.tag().onlyOther())),
                new DamageScore(s.damage().score(), s.damage().current(), s.damage().other()),
                new CountScore(s.count().score(), s.count().current(), s.count().other()));
    }

    private static List<Tag> tags(List<String> codes) {
        return codes.stream().map(code -> new Tag(code, CheckItems.nameOf(code))).toList();
    }
}
