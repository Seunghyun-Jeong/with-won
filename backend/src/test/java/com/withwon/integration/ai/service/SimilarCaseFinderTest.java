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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 비슷한 사례 후보 찾기: 비교 대상 고르기, 결정 값과 check_results 읽기, 후보 추리기, 입력 굳히기
class SimilarCaseFinderTest {

    private static final long CURRENT = 1;
    private static final String SEED_FORMAT = "{\"lines\":[{\"itemCode\":\"FT_GAVE_ID\",\"txId\":null,\"status\":\"APPLIES\"},"
            + "{\"itemCode\":\"EX_CARD\",\"txId\":11,\"status\":\"NOT_APPLIES\"},{\"itemCode\":\"EX_CARD\",\"txId\":12,\"status\":\"APPLIES\"}],\"unlinkedTags\":[]}";
    private static final String TEAM_FORMAT = "{\"EX_CARD-22001\":\"NOT_APPLIES\",\"EX_CARD-22002\":\"APPLIES\",\"FT_GAVE_ID\":\"APPLIES\",\"EX_FACE-22001\":\"NEEDS_CHECK\"}";

    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final SimilarCaseFinder finder = new SimilarCaseFinder(decisions, transactions, queries);
    private final Map<Long, AiAnalysisVersion> taggings = new HashMap<>();
    private final Map<Long, AiAnalysisVersion> summaries = new HashMap<>();
    private final Map<Long, AiAnalysisVersion> fraudTypes = new HashMap<>();
    private final List<Decision> pooled = new ArrayList<>();
    private final List<IncidentDamageProjection> damages = new ArrayList<>();

    @BeforeEach
    void 현재_사건은_태그_없음_피해_100만원이고_질의는_모아_둔_값에서_답한다() {
        taggings.put(CURRENT, row(100, CURRENT, "{\"type\":\"TAGGING\",\"tags\":[]}"));
        damages.add(damage(CURRENT, "1000000"));
        when(decisions.findLatestCompensationDecisionsExcluding(CURRENT)).thenReturn(pooled);
        when(queries.taggingRows(anyCollection())).thenAnswer(inv -> pick(taggings, inv.getArgument(0)));
        when(queries.appliedSummaryRows(anyCollection())).thenAnswer(inv -> pick(summaries, inv.getArgument(0)));
        when(queries.fraudTypeRows(anyCollection())).thenAnswer(inv -> pick(fraudTypes, inv.getArgument(0)));
        when(transactions.sumSelectedOutgoingByIncident(anyCollection())).thenReturn(damages);
    }

    private static Map<Long, AiAnalysisVersion> pick(Map<Long, AiAnalysisVersion> all, Collection<Long> ids) {
        Map<Long, AiAnalysisVersion> result = new HashMap<>();
        all.forEach((k, v) -> {
            if (ids.contains(k)) {
                result.put(k, v);
            }
        });
        return result;
    }

    private static AiAnalysisVersion row(long id, long incidentId, String data) {
        AiAnalysisVersion row = mock(AiAnalysisVersion.class);
        when(row.getId()).thenReturn(id);
        when(row.getAiJobId()).thenReturn(id);
        when(row.getIncidentId()).thenReturn(incidentId);
        when(row.getAnalysisData()).thenReturn(data);
        return row;
    }

    private static AiAnalysisVersion tagging(long id, long incidentId, String... codes) {
        StringBuilder tags = new StringBuilder();
        for (String code : codes) {
            tags.append(tags.isEmpty() ? "" : ",").append("{\"itemCode\":\"").append(code).append("\",\"status\":\"VERIFIED\"}");
        }
        return row(id, incidentId, "{\"type\":\"TAGGING\",\"tags\":[" + tags + "]}");
    }

    private static AiAnalysisVersion fraudType(long id, long incidentId, String type) {
        return row(id, incidentId, "{\"type\":\"FRAUD_TYPE\",\"fraudType\":\"" + type + "\",\"reason\":{\"displayText\":\"이유\"}}");
    }

    private static Decision decision(long id, long incidentId, String type, String rate, String calculationData, String checkResults) {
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
            when(calc.getCheckResults()).thenReturn(checkResults);
            when(d.getCalculation()).thenReturn(calc);
        }
        return d;
    }

    private static IncidentDamageProjection damage(long incidentId, String amount) {
        IncidentDamageProjection p = mock(IncidentDamageProjection.class);
        when(p.getIncidentId()).thenReturn(incidentId);
        when(p.getTotalAmount()).thenReturn(new BigDecimal(amount));
        when(p.getTransactionCount()).thenReturn(1L);
        return p;
    }

    /** 결정이 난 사건 하나를 후보가 될 수 있게 모두 갖춘다(태깅, 요약, 결정). 수법은 따로 넣는다. */
    private void decided(long incidentId, String type, String rate, String checkResults) {
        pooled.add(decision(incidentId * 10, incidentId, type, rate, "[]", checkResults));
        taggings.put(incidentId, tagging(incidentId * 100, incidentId));
        summaries.put(incidentId, row(incidentId * 1000, incidentId, "{\"type\":\"SUMMARY\",\"sentences\":[]}"));
    }

    private List<SimilarCaseFinder.Candidate> rank(String... currentItems) {
        return finder.rank(CURRENT, Set.of(currentItems)).orElseThrow().candidates();
    }

    // ---- check_results 읽기 ----

    @Test
    void 시드_모양_check_results에서_해당_항목_코드를_읽는다() {
        assertThat(SimilarCaseFinder.appliedItemCodes(SEED_FORMAT)).contains(Set.of("FT_GAVE_ID", "EX_CARD"));
    }

    @Test
    void 팀원_계산_화면_모양은_targetId에서_거래_id를_떼고_해당만_읽는다() {
        assertThat(SimilarCaseFinder.appliedItemCodes(TEAM_FORMAT)).contains(Set.of("FT_GAVE_ID", "EX_CARD"));
        assertThat(SimilarCaseFinder.appliedItemCodes("{}")).contains(Set.of());
    }

    @Test
    void 모르는_모양의_check_results는_비어_있다() {
        assertThat(SimilarCaseFinder.appliedItemCodes("[]")).isEmpty();
        assertThat(SimilarCaseFinder.appliedItemCodes("not json")).isEmpty();
        assertThat(SimilarCaseFinder.appliedItemCodes("{\"lines\":{}}")).isEmpty();
        assertThat(SimilarCaseFinder.appliedItemCodes("{\"EX_CARD-1\":true}")).isEmpty();
        assertThat(SimilarCaseFinder.appliedItemCodes("{\"NO_SUCH_ITEM\":\"APPLIES\"}")).isEmpty();
        assertThat(SimilarCaseFinder.appliedItemCodes("{\"lines\":[{\"itemCode\":\"FT_GAVE_ID\"}]}")).isEmpty();
    }

    @Test
    void 모르는_모양의_계산_기록을_가진_사건은_후보에서_빠진다() {
        decided(2, "APPROVE", "30", "[1,2]");
        decided(3, "APPROVE", "30", TEAM_FORMAT);

        assertThat(rank()).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(3L);
    }

    @Test
    void 계산_기록이_없는_반려는_해당_항목이_빈_집합이다() {
        pooled.add(decision(20, 2, "REJECT", null, null, null));
        taggings.put(2L, tagging(200, 2));
        summaries.put(2L, row(2000, 2, "{}"));

        var candidates = rank();

        assertThat(candidates).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(2L);
        // 현재 사건도 해당 항목이 없으니 판정 점수는 만점이다.
        assertThat(candidates.getFirst().score().items().score()).isEqualTo(40);
    }

    // ---- 비교 대상과 결정 값 ----

    @Test
    void 현재_사건의_태깅_결과가_없으면_비어_있다() {
        taggings.remove(CURRENT);

        assertThat(finder.rank(CURRENT, Set.of())).isEmpty();
    }

    @Test
    void 태깅이나_요약_결과가_없는_사건은_후보에서_빠진다() {
        decided(2, "APPROVE", "30", "{}");
        decided(3, "APPROVE", "30", "{}");
        decided(4, "APPROVE", "30", "{}");
        taggings.remove(3L);
        summaries.remove(4L);

        assertThat(rank()).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(2L);
    }

    @Test
    void 결정_값은_Decision_상수로_읽고_모르는_값은_뺀다() {
        decided(2, "APPROVE", "30", "{}");
        decided(3, "APPROVE", "40", "{}");
        decided(4, "REJECT", "0", "{}");
        decided(5, "SUBMIT_TO_FSS", null, "{}");

        var candidates = rank();

        assertThat(candidates).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactlyInAnyOrder(2L, 3L, 4L);
        var byIncident = candidates.stream().collect(java.util.stream.Collectors.toMap(SimilarCaseFinder.Candidate::incidentId, c -> c));
        assertThat(byIncident.get(2L).decision().kind()).isEqualTo(CaseDecision.Kind.APPROVED);
        assertThat(byIncident.get(2L).decision().rate()).isEqualByComparingTo("30");
        assertThat(byIncident.get(3L).decision().rate()).isEqualByComparingTo("40");
        assertThat(byIncident.get(4L).decision().kind()).isEqualTo(CaseDecision.Kind.REJECTED);
    }

    @Test
    void 반려의_rate_0은_비율로_읽지_않고_rejectKind를_읽는다() {
        pooled.add(decision(20, 2, "REJECT", "0", "{\"rejectKind\":\"EXCLUDED\"}", "{}"));
        pooled.add(decision(30, 3, "REJECT", "0", "{\"rejectKind\":\"GROSS_NEGLIGENCE\"}", "{}"));
        pooled.add(decision(40, 4, "REJECT", "0", "{\"rejectKind\":null}", "{}"));
        for (long id = 2; id <= 4; id++) {
            taggings.put(id, tagging(id * 100, id));
            summaries.put(id, row(id * 1000, id, "{}"));
        }

        var byIncident = rank().stream().collect(java.util.stream.Collectors.toMap(SimilarCaseFinder.Candidate::incidentId,
                SimilarCaseFinder.Candidate::decision));

        assertThat(byIncident.get(2L).kind()).isEqualTo(CaseDecision.Kind.REJECTED);
        assertThat(byIncident.get(2L).rate()).isNull();
        assertThat(byIncident.get(2L).amount()).isNull();
        assertThat(byIncident.get(2L).rejectKind()).isEqualTo(CaseDecision.RejectKind.EXCLUDED);
        assertThat(byIncident.get(3L).rejectKind()).isEqualTo(CaseDecision.RejectKind.GROSS_NEGLIGENCE);
        assertThat(byIncident.get(4L).rejectKind()).isNull();
    }

    @Test
    void 승인인데_계산_기록이_없으면_대상에서_뺀다() {
        pooled.add(decision(20, 2, "APPROVE", null, null, null));
        taggings.put(2L, tagging(200, 2));
        summaries.put(2L, row(2000, 2, "{}"));

        assertThat(rank()).isEmpty();
    }

    // ---- 점수와 추리기 ----

    @Test
    void 판정이_같고_수법이_같은_사건이_앞에_온다() {
        decided(2, "APPROVE", "30", TEAM_FORMAT);
        decided(3, "REJECT", "0", "{\"FT_GAVE_ID\":\"APPLIES\"}");
        fraudTypes.put(CURRENT, fraudType(1, CURRENT, "LOAN_SCAM"));
        fraudTypes.put(3L, fraudType(2, 3, "LOAN_SCAM"));
        fraudTypes.put(2L, fraudType(3, 2, "SMISHING"));

        var candidates = rank("FT_GAVE_ID");

        // 사건 3: 판정 40 + 태그 30 + 수법 20 + 피해액 0(피해 없음) = 90, 사건 2: 판정 20 + 태그 30 + 0 + 0 = 50
        assertThat(candidates).extracting(SimilarCaseFinder.Candidate::incidentId).containsExactly(3L, 2L);
        assertThat(candidates.get(0).score().total()).isEqualTo(90);
        assertThat(candidates.get(1).score().total()).isEqualTo(50);
        assertThat(candidates.get(1).score().items().common()).containsExactly("FT_GAVE_ID");
        assertThat(candidates.get(1).score().items().onlyOther()).containsExactly("EX_CARD");
    }

    @Test
    void 수법_결과가_없는_사건은_후보에_남고_수법은_0점이다() {
        decided(2, "APPROVE", "30", "{}");
        fraudTypes.put(CURRENT, fraudType(1, CURRENT, "LOAN_SCAM"));

        var candidate = rank().getFirst();

        assertThat(candidate.score().fraud().score()).isZero();
        assertThat(candidate.fraudTypeVersionId()).isNull();
    }

    @Test
    void 피해_거래가_없는_사건은_0원으로_세어_피해액_점수가_0이다() {
        decided(2, "APPROVE", "30", "{}");
        damages.clear();

        var ranking = finder.rank(CURRENT, Set.of()).orElseThrow();

        assertThat(ranking.current().damage()).isEqualByComparingTo("0");
        assertThat(ranking.candidates().getFirst().score().damage().score()).isZero();
    }

    @Test
    void 후보는_10건이고_지급과_반려가_각각_3건_이상이다() {
        for (long id = 2; id <= 13; id++) {
            decided(id, "REJECT", "0", "{}");
        }
        for (long id = 14; id <= 16; id++) {
            decided(id, "APPROVE", "30", "{\"FT_GAVE_ID\":\"APPLIES\"}");
        }

        var candidates = rank();

        assertThat(candidates).hasSize(10);
        assertThat(candidates.stream().filter(c -> c.decision().kind() == CaseDecision.Kind.APPROVED)).hasSize(3);
    }

    @Test
    void 같은_입력이면_같은_후보와_순서다() {
        for (long id = 2; id <= 15; id++) {
            decided(id, id % 3 == 0 ? "APPROVE" : "REJECT", id % 3 == 0 ? "30" : "0", id % 2 == 0 ? "{}" : "{\"FT_GAVE_ID\":\"APPLIES\"}");
        }

        assertThat(rank("FT_GAVE_ID")).isEqualTo(rank("FT_GAVE_ID"));
    }

    // ---- 입력 굳히기 ----

    private void current요약(long id) {
        AiAnalysisVersion summary = mock(AiAnalysisVersion.class);
        when(summary.getId()).thenReturn(id);
        when(queries.reflection(CURRENT, JobType.SUMMARY)).thenReturn(new AnalysisQueryService.Reflection(summary, List.of()));
    }

    @Test
    void 입력은_현재_사건의_해당_항목과_후보의_결과_버전_결정_점수를_굳힌다() {
        decided(2, "APPROVE", "30", "{}");
        fraudTypes.put(CURRENT, fraudType(7, CURRENT, "LOAN_SCAM"));
        current요약(1000);

        SimilarInputs inputs = finder.inputs(finder.rank(CURRENT, Set.of("FT_NO_LOCK", "EX_CARD")).orElseThrow());

        assertThat(inputs.current().incidentId()).isEqualTo(CURRENT);
        assertThat(inputs.current().taggingVersionId()).isEqualTo(100);
        assertThat(inputs.current().summaryVersionId()).isEqualTo(1000);
        assertThat(inputs.current().fraudTypeVersionId()).isEqualTo(7L);
        assertThat(inputs.current().decisionId()).isNull();
        assertThat(inputs.currentItemCodes()).containsExactly("EX_CARD", "FT_NO_LOCK");
        assertThat(inputs.candidates()).hasSize(1);
        var candidate = inputs.candidates().getFirst();
        assertThat(candidate.incidentId()).isEqualTo(2);
        assertThat(candidate.taggingVersionId()).isEqualTo(200);
        assertThat(candidate.summaryVersionId()).isEqualTo(2000);
        assertThat(candidate.fraudTypeVersionId()).isNull();
        assertThat(candidate.decisionId()).isEqualTo(20);
        assertThat(candidate.score()).isNotNull();
    }

    @Test
    void 비교할_사례가_없거나_현재_사건의_요약_결과가_없으면_만들_수_없다() {
        assertThatThrownBy(() -> finder.inputs(finder.rank(CURRENT, Set.of()).orElseThrow()))
                .isInstanceOf(SimilarCaseUnavailableException.class).hasMessageContaining("사례가 없습니다");

        decided(2, "APPROVE", "30", "{}");
        when(queries.reflection(any(Long.class), any(JobType.class))).thenReturn(new AnalysisQueryService.Reflection(null, List.of()));
        assertThatThrownBy(() -> finder.inputs(finder.rank(CURRENT, Set.of()).orElseThrow()))
                .isInstanceOf(SimilarCaseUnavailableException.class).hasMessageContaining("요약 결과가 아직 없어");
    }
}
