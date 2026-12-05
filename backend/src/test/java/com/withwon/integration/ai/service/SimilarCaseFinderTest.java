package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.SimilarCaseUnavailableException;
import com.withwon.domain.application.Application;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.transaction.IncidentDamageProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.SimilarInputs;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 비슷한 사례 찾기: 비교 대상 고르기, 결정 값 읽기, 정렬, 설명 입력
class SimilarCaseFinderTest {

    private static final long CURRENT = 1;
    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final SimilarCaseFinder finder = new SimilarCaseFinder(decisions, transactions, queries);

    @BeforeEach
    void 현재_사건은_태그_없음_피해_100만원_1건이다() {
        AiAnalysisVersion row = tagging(100, CURRENT);
        when(queries.taggingRows(List.of(CURRENT))).thenReturn(Map.of(CURRENT, row));
    }

    private static AiAnalysisVersion tagging(long id, long incidentId, String... codes) {
        AiAnalysisVersion row = mock(AiAnalysisVersion.class);
        when(row.getId()).thenReturn(id);
        when(row.getAiJobId()).thenReturn(id);
        when(row.getIncidentId()).thenReturn(incidentId);
        StringBuilder tags = new StringBuilder();
        for (String code : codes) {
            tags.append(tags.isEmpty() ? "" : ",").append("{\"itemCode\":\"").append(code).append("\",\"status\":\"VERIFIED\"}");
        }
        when(row.getAnalysisData()).thenReturn("{\"type\":\"TAGGING\",\"tags\":[" + tags + "]}");
        return row;
    }

    private static Decision decision(long id, long incidentId, String type, String rate, String calculationData) {
        Decision d = mock(Decision.class);
        Application app = mock(Application.class);
        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(incidentId);
        when(incident.getIncidentNumber()).thenReturn("INC-" + incidentId);
        when(app.getIncident()).thenReturn(incident);
        when(d.getId()).thenReturn(id);
        when(d.getApplication()).thenReturn(app);
        when(d.getDecisionType()).thenReturn(type);
        if (rate != null || calculationData != null) {
            CompensationCalculation calc = mock(CompensationCalculation.class);
            when(calc.getRate()).thenReturn(rate == null ? BigDecimal.ZERO : new BigDecimal(rate));
            when(calc.getCompensationAmount()).thenReturn(new BigDecimal("500000"));
            when(calc.getCalculationData()).thenReturn(calculationData);
            when(d.getCalculation()).thenReturn(calc);
        }
        return d;
    }

    private static IncidentDamageProjection damage(long incidentId, String amount, long count) {
        IncidentDamageProjection p = mock(IncidentDamageProjection.class);
        when(p.getIncidentId()).thenReturn(incidentId);
        when(p.getTotalAmount()).thenReturn(new BigDecimal(amount));
        when(p.getTransactionCount()).thenReturn(count);
        return p;
    }

    private void pool(List<Decision> pooled, Map<Long, AiAnalysisVersion> taggings, List<IncidentDamageProjection> damages) {
        when(decisions.findLatestCompensationDecisionsExcluding(CURRENT)).thenReturn(pooled);
        when(queries.taggingRows(anyCollection())).thenAnswer(inv -> {
            java.util.Collection<Long> ids = inv.getArgument(0);
            Map<Long, AiAnalysisVersion> result = new java.util.HashMap<>();
            if (ids.contains(CURRENT)) {
                result.put(CURRENT, tagging(100, CURRENT));
            }
            taggings.forEach((k, v) -> {
                if (ids.contains(k)) {
                    result.put(k, v);
                }
            });
            return result;
        });
        when(transactions.sumSelectedOutgoingByIncident(anyCollection())).thenReturn(damages);
    }

    @Test
    void 현재_사건의_태깅_결과가_없으면_비어_있다() {
        when(queries.taggingRows(List.of(CURRENT))).thenReturn(Map.of());

        assertThat(finder.rank(CURRENT)).isEmpty();
    }

    @Test
    void 태깅_결과가_없는_사건은_빠진다() {
        pool(List.of(decision(11, 2, "APPROVE", "30", "[]"), decision(12, 3, "APPROVE", "30", "[]")),
                Map.of(2L, tagging(200, 2)), List.of());

        assertThat(finder.rank(CURRENT).orElseThrow().candidates()).extracting(SimilarCaseFinder.Candidate::incidentId)
                .containsExactly(2L);
    }

    @Test
    void 결정_값은_백엔드_값과_시드_값을_같은_뜻으로_읽고_모르는_값은_뺀다() {
        pool(List.of(
                        decision(11, 2, "APPROVE", "30", "[]"),
                        decision(12, 3, "APPROVED", "40", "{}"),
                        decision(13, 4, "REJECT", "0", "[]"),
                        decision(14, 5, "REJECTED", "0", "{\"rejectKind\":\"EXCLUDED\"}"),
                        decision(15, 6, "SUBMIT_TO_FSS", null, null)),
                Map.of(2L, tagging(200, 2), 3L, tagging(300, 3), 4L, tagging(400, 4), 5L, tagging(500, 5), 6L, tagging(600, 6)),
                List.of());

        var candidates = finder.rank(CURRENT).orElseThrow().candidates();

        assertThat(candidates).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(2L, 3L, 4L, 5L);
        assertThat(candidates.get(0).decision().kind()).isEqualTo(CaseDecision.Kind.APPROVED);
        assertThat(candidates.get(0).decision().rate()).isEqualByComparingTo("30");
        assertThat(candidates.get(1).decision().rate()).isEqualByComparingTo("40");
    }

    @Test
    void 반려의_rate_0은_비율로_읽지_않고_rejectKind를_읽는다() {
        pool(List.of(
                        decision(11, 2, "REJECTED", "0", "{\"rejectKind\":\"EXCLUDED\"}"),
                        decision(12, 3, "REJECTED", "0", "{\"rejectKind\":\"GROSS_NEGLIGENCE\"}"),
                        decision(13, 4, "REJECT", null, null),
                        decision(14, 5, "REJECTED", "0", "{\"rejectKind\":null}")),
                Map.of(2L, tagging(200, 2), 3L, tagging(300, 3), 4L, tagging(400, 4), 5L, tagging(500, 5)), List.of());

        var byIncident = finder.rank(CURRENT).orElseThrow().candidates().stream()
                .collect(java.util.stream.Collectors.toMap(SimilarCaseFinder.Candidate::incidentId, SimilarCaseFinder.Candidate::decision));

        assertThat(byIncident.get(2L).kind()).isEqualTo(CaseDecision.Kind.REJECTED);
        assertThat(byIncident.get(2L).rate()).isNull();
        assertThat(byIncident.get(2L).amount()).isNull();
        assertThat(byIncident.get(2L).rejectKind()).isEqualTo(CaseDecision.RejectKind.EXCLUDED);
        assertThat(byIncident.get(3L).rejectKind()).isEqualTo(CaseDecision.RejectKind.GROSS_NEGLIGENCE);
        assertThat(byIncident.get(4L).rejectKind()).isNull();
        assertThat(byIncident.get(5L).rejectKind()).isNull();
    }

    @Test
    void 승인인데_계산_기록이_없으면_대상에서_뺀다() {
        pool(List.of(decision(11, 2, "APPROVE", null, null)), Map.of(2L, tagging(200, 2)), List.of());

        assertThat(finder.rank(CURRENT).orElseThrow().candidates()).isEmpty();
    }

    @Test
    void 점수_내림차순_같으면_사건_id_오름차순으로_상위_5건만_준다() {
        // 현재 사건은 태그 없음, 피해 100만원, 1건. 사건 2~8은 모두 태그 없음이라 태그 70점이고 피해액으로 점수가 갈린다.
        List<Decision> pooled = new java.util.ArrayList<>();
        Map<Long, AiAnalysisVersion> taggings = new java.util.HashMap<>();
        List<IncidentDamageProjection> damages = new java.util.ArrayList<>(List.of(damage(CURRENT, "1000000", 1)));
        for (long id = 2; id <= 8; id++) {
            pooled.add(decision(id * 10, id, "APPROVE", "30", "[]"));
            taggings.put(id, tagging(id * 100, id));
            // 사건 8, 7은 피해액이 크게 달라 점수가 낮고, 나머지는 같은 점수
            damages.add(damage(id, id >= 7 ? "9000000" : "1000000", 1));
        }
        pool(pooled, taggings, damages);

        var candidates = finder.rank(CURRENT).orElseThrow().candidates();

        assertThat(candidates).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(2L, 3L, 4L, 5L, 6L);
        assertThat(candidates.getFirst().score().total()).isEqualTo(100);
    }

    @Test
    void 피해_거래가_없는_사건은_0원_0건으로_센다() {
        pool(List.of(decision(11, 2, "APPROVE", "30", "[]")), Map.of(2L, tagging(200, 2)), List.of());

        var ranking = finder.rank(CURRENT).orElseThrow();

        assertThat(ranking.current().damage()).isEqualByComparingTo("0");
        assertThat(ranking.current().txCount()).isZero();
        assertThat(ranking.candidates().getFirst().score().damage().score()).isZero();
    }

    @Test
    void 설명_입력은_현재_사건과_상위_3건의_결과_버전과_결정이다() {
        List<Decision> pooled = new java.util.ArrayList<>();
        Map<Long, AiAnalysisVersion> taggings = new java.util.HashMap<>();
        for (long id = 2; id <= 5; id++) {
            pooled.add(decision(id * 10, id, "APPROVE", "30", "[]"));
            taggings.put(id, tagging(id * 100, id));
        }
        pool(pooled, taggings, List.of());
        for (long id = 1; id <= 5; id++) {
            AiAnalysisVersion summary = mock(AiAnalysisVersion.class);
            when(summary.getId()).thenReturn(id * 1000);
            when(queries.reflection(id, JobType.SUMMARY)).thenReturn(new AnalysisQueryService.Reflection(summary, List.of()));
        }

        SimilarInputs inputs = finder.inputs(finder.rank(CURRENT).orElseThrow());

        assertThat(inputs.current().incidentId()).isEqualTo(CURRENT);
        assertThat(inputs.current().taggingVersionId()).isEqualTo(100);
        assertThat(inputs.current().summaryVersionId()).isEqualTo(1000);
        assertThat(inputs.current().decisionId()).isNull();
        assertThat(inputs.cases()).hasSize(3);
        assertThat(inputs.cases().getFirst().incidentId()).isEqualTo(2);
        assertThat(inputs.cases().getFirst().taggingVersionId()).isEqualTo(200);
        assertThat(inputs.cases().getFirst().summaryVersionId()).isEqualTo(2000);
        assertThat(inputs.cases().getFirst().decisionId()).isEqualTo(20);
    }

    @Test
    void 비교할_사례가_없거나_요약_결과가_없으면_설명을_만들_수_없다() {
        pool(List.of(), Map.of(), List.of());
        assertThatThrownBy(() -> finder.inputs(finder.rank(CURRENT).orElseThrow()))
                .isInstanceOf(SimilarCaseUnavailableException.class).hasMessageContaining("사례가 없습니다");

        pool(List.of(decision(11, 2, "APPROVE", "30", "[]")), Map.of(2L, tagging(200, 2)), List.of());
        when(queries.reflection(any(Long.class), any(JobType.class))).thenReturn(new AnalysisQueryService.Reflection(null, List.of()));
        assertThatThrownBy(() -> finder.inputs(finder.rank(CURRENT).orElseThrow()))
                .isInstanceOf(SimilarCaseUnavailableException.class).hasMessageContaining("요약 결과가 아직 없어");
    }
}
