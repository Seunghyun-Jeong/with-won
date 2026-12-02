package com.withwon.employee.compensation.service;

import static com.withwon.employee.compensation.service.CompJudgeService.Status.APPLIES;
import static com.withwon.employee.compensation.service.CompJudgeService.Status.NEEDS_CHECK;
import static com.withwon.employee.compensation.service.CompJudgeService.Status.NOT_APPLIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.withwon.employee.compensation.service.CompJudgeService.Status;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Candidate;
import com.withwon.employee.compensation.service.SimilarCaseComparer.CaseView;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Comparison;
import com.withwon.employee.compensation.service.SimilarCaseComparer.ItemLine;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class SimilarCaseComparerTest {

    private static final String LOCK = "FT_NO_LOCK";
    private static final String COPY = "FT_ID_COPY_STORED";
    private static final String MEMO = "FT_PW_MEMO";
    private static final String LINK = "FT_SMISHING_LINK";

    private final SimilarCaseComparer comparer = new SimilarCaseComparer();

    private static ItemLine l(String code, Status status) {
        return new ItemLine(code, null, status);
    }

    private static ItemLine tx(String code, long txId, Status status) {
        return new ItemLine(code, txId, status);
    }

    private static List<ItemLine> faults(Status lock, Status copy, Status memo, Status link) {
        return List.of(l(LOCK, lock), l(COPY, copy), l(MEMO, memo), l(LINK, link));
    }

    private static Candidate cand(long id, String rate, String rejectKind, List<ItemLine> lines) {
        return new Candidate(id, rate == null ? null : new BigDecimal(rate), rejectKind, lines);
    }

    private static final List<ItemLine> SUBJECT = faults(APPLIES, APPLIES, NOT_APPLIES, NOT_APPLIES);

    @Test
    void 일치_비율_순서대로_상위_5건을_내고_동점은_비교_항목_수와_사건_번호로_가른다() {
        Comparison result = comparer.compare(SUBJECT, List.of(
                cand(15, "50.00", null, faults(NOT_APPLIES, NOT_APPLIES, APPLIES, APPLIES)),
                cand(14, "0.00", "GROSS_NEGLIGENCE", List.of(l(LOCK, APPLIES), l(COPY, NOT_APPLIES))),
                cand(13, "10.00", null, faults(APPLIES, APPLIES, NOT_APPLIES, APPLIES)),
                cand(12, "20.00", null, faults(APPLIES, APPLIES, NOT_APPLIES, APPLIES)),
                cand(11, "30.00", null, List.of(l(LOCK, APPLIES), l(COPY, APPLIES))),
                cand(10, "40.00", null, SUBJECT)));

        assertThat(result.cases()).extracting(CaseView::incidentId).containsExactly(10L, 11L, 12L, 13L, 14L);
        assertThat(result.cases().get(0).matchRatio()).isEqualByComparingTo("1.0000");
        assertThat(result.cases().get(1).matchRatio()).isEqualByComparingTo("1.0000");
        assertThat(result.cases().get(1).comparedCount()).isEqualTo(2);
        assertThat(result.cases().get(2).matchedCount()).isEqualTo(3);
        assertThat(result.cases().get(2).comparedCount()).isEqualTo(4);
        assertThat(result.cases().get(2).matchRatio()).isEqualByComparingTo("0.7500");
        assertThat(result.cases().get(4).matchRatio()).isEqualByComparingTo("0.5000");
    }

    @Test
    void 분수를_정확히_견준다_1대3과_2대6은_같은_비율이라_비교_항목이_많은_쪽이_앞() {
        List<ItemLine> subject = List.of(l(LOCK, APPLIES), l(COPY, APPLIES), l(MEMO, APPLIES), l(LINK, APPLIES),
                l("FT_MALICIOUS_APP", APPLIES), l("FT_GAVE_ID", APPLIES));
        Comparison result = comparer.compare(subject, List.of(
                cand(1, "10", null, List.of(l(LOCK, APPLIES), l(COPY, NOT_APPLIES), l(MEMO, NOT_APPLIES))),
                cand(2, "10", null, List.of(l(LOCK, APPLIES), l(COPY, APPLIES), l(MEMO, NOT_APPLIES), l(LINK, NOT_APPLIES),
                        l("FT_MALICIOUS_APP", NOT_APPLIES), l("FT_GAVE_ID", NOT_APPLIES)))));

        assertThat(result.cases()).extracting(CaseView::incidentId).containsExactly(2L, 1L);
    }

    @Test
    void 중앙값과_범위_홀수건() {
        Comparison result = comparer.compare(SUBJECT, List.of(
                cand(1, "40.00", null, SUBJECT), cand(2, "10.00", null, SUBJECT), cand(3, "30.00", null, SUBJECT)));

        assertThat(result.stats().count()).isEqualTo(3);
        assertThat(result.stats().median()).isEqualByComparingTo("30.00");
        assertThat(result.stats().min()).isEqualByComparingTo("10.00");
        assertThat(result.stats().max()).isEqualByComparingTo("40.00");
    }

    @Test
    void 중앙값_짝수건은_가운데_둘의_평균을_소수_둘째자리로_반올림() {
        Comparison result = comparer.compare(SUBJECT, List.of(
                cand(1, "10.00", null, SUBJECT), cand(2, "25.00", null, SUBJECT),
                cand(3, "30.00", null, SUBJECT), cand(4, "5.00", null, SUBJECT)));

        assertThat(result.stats().median()).isEqualByComparingTo("17.50");
        assertThat(result.stats().median().scale()).isEqualTo(2);
        assertThat(result.stats().min()).isEqualByComparingTo("5.00");
        assertThat(result.stats().max()).isEqualByComparingTo("30.00");
    }

    @Test
    void 통계는_상위_5건만으로_낸다() {
        Comparison result = comparer.compare(SUBJECT, List.of(
                cand(1, "10.00", null, SUBJECT), cand(2, "10.00", null, SUBJECT), cand(3, "10.00", null, SUBJECT),
                cand(4, "10.00", null, SUBJECT), cand(5, "10.00", null, SUBJECT),
                cand(6, "50.00", null, faults(NOT_APPLIES, NOT_APPLIES, APPLIES, APPLIES))));

        assertThat(result.stats().count()).isEqualTo(5);
        assertThat(result.stats().max()).isEqualByComparingTo("10.00");
    }

    @Test
    void NEEDS_CHECK_항목은_비교_수에서_빠지고_같은_항목도_다른_항목도_아니다() {
        List<ItemLine> subject = faults(APPLIES, NEEDS_CHECK, NOT_APPLIES, APPLIES);
        Comparison result = comparer.compare(subject, List.of(
                cand(1, "20.00", null, faults(APPLIES, APPLIES, NEEDS_CHECK, NOT_APPLIES))));

        CaseView only = result.cases().get(0);
        assertThat(only.comparedCount()).isEqualTo(2);
        assertThat(only.matchedCount()).isEqualTo(1);
        assertThat(only.sameItems()).extracting(i -> i.code()).containsExactly(LOCK);
        assertThat(only.differentItems()).extracting(i -> i.code()).containsExactly(LINK);
        assertThat(only.differentItems().get(0).status()).isEqualTo(APPLIES);
        assertThat(only.differentItems().get(0).otherStatus()).isEqualTo(NOT_APPLIES);
        assertThat(only.sameItems().get(0).name()).isEqualTo("휴대폰 잠금 없음");
    }

    @Test
    void 비교_항목이_하나도_없는_후보는_뺀다() {
        List<ItemLine> subject = faults(NEEDS_CHECK, NEEDS_CHECK, APPLIES, APPLIES);
        Comparison result = comparer.compare(subject, List.of(
                cand(1, "20.00", null, faults(APPLIES, APPLIES, NEEDS_CHECK, NEEDS_CHECK))));

        assertThat(result.cases()).isEmpty();
        assertThat(result.stats()).isNull();
    }

    @Test
    void 거래_범위_항목은_줄을_사건_단위로_모은다_하나라도_해당이면_해당_모두_비해당이면_비해당_나머지는_확인필요() {
        List<ItemLine> subject = List.of(tx("EX_SELF_ORDER", 1, APPLIES), tx("EX_SELF_ORDER", 2, NOT_APPLIES),
                tx("EX_WARNED", 1, NOT_APPLIES), tx("EX_WARNED", 2, NOT_APPLIES));
        Comparison result = comparer.compare(subject, List.of(
                cand(1, "20.00", null, List.of(tx("EX_SELF_ORDER", 9, NOT_APPLIES), tx("EX_SELF_ORDER", 10, NOT_APPLIES),
                        tx("EX_SELF_ORDER", 11, NOT_APPLIES), tx("EX_WARNED", 9, NOT_APPLIES), tx("EX_WARNED", 10, NOT_APPLIES),
                        tx("EX_WARNED", 11, NEEDS_CHECK)))));

        CaseView only = result.cases().get(0);
        assertThat(only.comparedCount()).isEqualTo(1);
        assertThat(only.differentItems()).extracting(i -> i.code()).containsExactly("EX_SELF_ORDER");
        assertThat(only.differentItems().get(0).status()).isEqualTo(APPLIES);
        assertThat(only.differentItems().get(0).otherStatus()).isEqualTo(NOT_APPLIES);
    }

    @Test
    void 사건_범위_제외_항목이_해당이면_제외_사건이고_제외_사건끼리만_비교한다() {
        List<ItemLine> subject = List.of(l("EX_FAMILY", APPLIES), l(LOCK, NOT_APPLIES));
        Comparison result = comparer.compare(subject, List.of(
                cand(1, "30.00", null, List.of(l("EX_FAMILY", APPLIES), l(LOCK, NOT_APPLIES))),
                cand(2, "0.00", "EXCLUDED", List.of(l("EX_FAMILY", NOT_APPLIES), l(LOCK, APPLIES))),
                cand(3, "0.00", "EXCLUDED", List.of(l("EX_FAMILY", APPLIES), l(LOCK, APPLIES)))));

        assertThat(result.group()).isEqualTo(SimilarCaseComparer.Group.EXCLUDED);
        assertThat(result.cases()).extracting(CaseView::incidentId).containsExactly(3L, 2L);
        assertThat(result.cases()).allSatisfy(c -> {
            assertThat(c.rate()).isNull();
            assertThat(c.rejectKind()).isEqualTo("EXCLUDED");
        });
        assertThat(result.stats()).isNull();
    }

    @Test
    void 모든_거래에_제외_항목이_해당이면_제외_사건_하나라도_빠지면_일반_사건() {
        List<ItemLine> allTx = List.of(tx("EX_CARD", 1, APPLIES), tx("EX_CARD", 2, NOT_APPLIES),
                tx("EX_FACE", 1, NOT_APPLIES), tx("EX_FACE", 2, APPLIES), l(LOCK, APPLIES));
        List<ItemLine> oneLeft = List.of(tx("EX_CARD", 1, APPLIES), tx("EX_CARD", 2, NOT_APPLIES),
                tx("EX_FACE", 1, NOT_APPLIES), tx("EX_FACE", 2, NOT_APPLIES), l(LOCK, APPLIES));

        assertThat(comparer.compare(allTx, List.of()).group()).isEqualTo(SimilarCaseComparer.Group.EXCLUDED);
        assertThat(comparer.compare(oneLeft, List.of()).group()).isEqualTo(SimilarCaseComparer.Group.NORMAL);
    }

    @Test
    void 일반_사건은_제외_사건과_비교하지_않는다() {
        Comparison result = comparer.compare(SUBJECT, List.of(cand(1, "0.00", "EXCLUDED", SUBJECT)));

        assertThat(result.group()).isEqualTo(SimilarCaseComparer.Group.NORMAL);
        assertThat(result.cases()).isEmpty();
        assertThat(result.stats()).isNull();
    }

    @Test
    void 중과실_0퍼센트는_일반_사건이라_통계에_그대로_들어간다() {
        Comparison result = comparer.compare(SUBJECT, List.of(
                cand(1, "0.00", "GROSS_NEGLIGENCE", SUBJECT), cand(2, "40.00", null, SUBJECT)));

        assertThat(result.cases()).hasSize(2);
        assertThat(result.stats().min()).isEqualByComparingTo("0.00");
        assertThat(result.stats().median()).isEqualByComparingTo("20.00");
    }

    @Test
    void 후보가_없으면_사례는_빈_목록이고_통계는_null() {
        Comparison result = comparer.compare(SUBJECT, List.of());

        assertThat(result.cases()).isEmpty();
        assertThat(result.stats()).isNull();
    }

    @Test
    void 점검_항목_목록에_없는_코드가_나오면_예외() {
        assertThatThrownBy(() -> comparer.compare(List.of(l("NO_SUCH_ITEM", APPLIES)), List.of()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("NO_SUCH_ITEM");
    }
}
