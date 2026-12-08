package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.incident.FraudType;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import com.withwon.integration.ai.service.SimilarScorer.Ranked;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 비슷한 사례 점수와 후보 추리기: 큐도 DB도 모르는 순수 계산이라 경계값을 모두 확인한다.
class SimilarScorerTest {

    private static SimilarFacts facts(Set<String> items, Set<String> tags, FraudType fraud, long damage) {
        return new SimilarFacts(items, tags, fraud, BigDecimal.valueOf(damage));
    }

    private static SimilarScore.CodeSet items(Set<String> a, Set<String> b) {
        return SimilarScorer.score(facts(a, Set.of(), null, 100), facts(b, Set.of(), null, 100)).items();
    }

    private static SimilarScore.CodeSet tag(Set<String> a, Set<String> b) {
        return SimilarScorer.score(facts(Set.of(), a, null, 100), facts(Set.of(), b, null, 100)).tag();
    }

    private static int fraud(FraudType a, FraudType b) {
        return SimilarScorer.score(facts(Set.of(), Set.of(), a, 100), facts(Set.of(), Set.of(), b, 100)).fraud().score();
    }

    private static int damage(long a, long b) {
        return SimilarScorer.score(facts(Set.of(), Set.of(), null, a), facts(Set.of(), Set.of(), null, b)).damage().score();
    }

    /** 공통 common개, 합집합 union개인 두 코드 집합을 만들어 점수를 낸다. */
    private static int jaccard(int common, int union, boolean forItems) {
        Set<String> current = new TreeSet<>();
        Set<String> other = new TreeSet<>();
        for (int i = 0; i < common; i++) {
            current.add("C" + i);
            other.add("C" + i);
        }
        for (int i = 0; i < union - common; i++) {
            (i % 2 == 0 ? current : other).add("X" + i);
        }
        return (forItems ? items(current, other) : tag(current, other)).score();
    }

    @Test
    void 판정_집합이_둘_다_비면_40점이고_한쪽만_비면_0점이다() {
        assertThat(items(Set.of(), Set.of()).score()).isEqualTo(40);
        assertThat(items(Set.of("FT_NO_LOCK"), Set.of()).score()).isZero();
        assertThat(items(Set.of(), Set.of("FT_NO_LOCK")).score()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"1,2,20", "1,3,13", "2,3,27", "1,1,40", "3,4,30", "1,6,7"})
    void 판정은_Jaccard에_40을_곱해_소수점_첫째_자리에서_반올림한다(int common, int union, int expected) {
        assertThat(jaccard(common, union, true)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"1,2,15", "1,3,10", "2,3,20", "1,1,30", "3,4,23"})
    void 태그는_Jaccard에_30을_곱해_소수점_첫째_자리에서_반올림한다(int common, int union, int expected) {
        assertThat(jaccard(common, union, false)).isEqualTo(expected);
    }

    @Test
    void 태그가_둘_다_없으면_30점이다() {
        assertThat(tag(Set.of(), Set.of()).score()).isEqualTo(30);
    }

    @Test
    void 코드_차이는_현재_사건에만_있는_코드와_상대에만_있는_코드로_나뉜다() {
        SimilarScore.CodeSet items = items(Set.of("B", "A"), Set.of("B", "C"));

        assertThat(items.common()).containsExactly("B");
        assertThat(items.onlyCurrent()).containsExactly("A");
        assertThat(items.onlyOther()).containsExactly("C");
        assertThat(items.score()).isEqualTo(13);
    }

    @Test
    void 수법이_같으면_20점이고_다르거나_한쪽이라도_모르면_0점이다() {
        assertThat(fraud(FraudType.LOAN_SCAM, FraudType.LOAN_SCAM)).isEqualTo(20);
        assertThat(fraud(FraudType.LOAN_SCAM, FraudType.SMISHING)).isZero();
        assertThat(fraud(null, FraudType.LOAN_SCAM)).isZero();
        assertThat(fraud(FraudType.LOAN_SCAM, null)).isZero();
        assertThat(fraud(null, null)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "1000,1000,10", "1000,2000,10", "2000,1000,10", "1000,2001,5", "1000,5000,5", "5000,1000,5",
            "1000,5001,0", "1000,10000,0", "0,1000,0", "1000,0,0", "0,0,0"})
    void 피해액은_큰_값이_작은_값의_2배_이하면_10점_5배_이하면_5점_넘으면_0점이다(long a, long b, int expected) {
        assertThat(damage(a, b)).isEqualTo(expected);
    }

    @Test
    void 합계는_항목_점수의_합이고_같은_입력에서는_항상_같다() {
        SimilarFacts current = facts(Set.of("A", "B"), Set.of("T1"), FraudType.LOAN_SCAM, 3_000_000);
        SimilarFacts other = facts(Set.of("B", "C"), Set.of("T1", "T2"), FraudType.LOAN_SCAM, 1_000_000);

        SimilarScore score = SimilarScorer.score(current, other);

        assertThat(score.total()).isEqualTo(score.items().score() + score.tag().score() + score.fraud().score()
                + score.damage().score()).isEqualTo(13 + 15 + 20 + 5);
        assertThat(SimilarScorer.score(current, other)).isEqualTo(score);
        assertThat(score.damage().current()).isEqualByComparingTo("3000000");
        assertThat(score.damage().other()).isEqualByComparingTo("1000000");
    }

    @Test
    void 모두_같으면_100점이다() {
        SimilarFacts same = facts(Set.of("A"), Set.of("T"), FraudType.SMISHING, 1_000_000);

        assertThat(SimilarScorer.score(same, same).total()).isEqualTo(100);
    }

    // ---- 후보 추리기 ----

    private static Ranked r(long id, boolean approved, int score) {
        return new Ranked(id, approved, score);
    }

    private static List<Long> ids(List<Ranked> list) {
        return list.stream().map(Ranked::incidentId).toList();
    }

    @Test
    void 후보는_점수_내림차순_같으면_사건_id_오름차순으로_10건이다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 14; id++) {
            all.add(r(id, id % 2 == 0, id <= 3 ? 90 : 50));
        }

        List<Ranked> picked = SimilarScorer.select(all);

        assertThat(picked).hasSize(SimilarScorer.CANDIDATE_SIZE);
        assertThat(ids(picked)).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
    }

    @Test
    void 후보가_10건_이하면_있는_만큼_점수_순이다() {
        assertThat(ids(SimilarScorer.select(List.of(r(3, true, 10), r(2, false, 30), r(1, true, 30))))).containsExactly(1L, 2L, 3L);
        assertThat(SimilarScorer.select(List.of())).isEmpty();
    }

    @Test
    void 지급이_10건_안에_3건_미만이면_밖에서_최고점부터_끌어오고_반려_최저점을_뺀다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 10; id++) {
            all.add(r(id, false, 100 - (int) id));
        }
        all.add(r(11, true, 40));
        all.add(r(12, true, 30));
        all.add(r(13, true, 20));
        all.add(r(14, true, 10));
        all.add(r(15, true, 5));

        List<Ranked> picked = SimilarScorer.select(all);

        // 지급 11, 12, 13이 들어오고 반려 중 점수가 낮은 10, 9, 8이 빠진다. 결과는 다시 점수 순이다.
        assertThat(ids(picked)).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 11L, 12L, 13L);
    }

    @Test
    void 지급이_10건_안에_이미_1건_있으면_2건만_끌어온다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 9; id++) {
            all.add(r(id, false, 100 - (int) id));
        }
        all.add(r(10, true, 91));
        all.add(r(11, true, 40));
        all.add(r(12, true, 30));
        all.add(r(13, true, 20));

        assertThat(ids(SimilarScorer.select(all))).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 10L, 11L, 12L);
    }

    @Test
    void 반려가_모자라면_반려를_끌어오고_지급_최저점을_뺀다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 12; id++) {
            all.add(r(id, true, 100 - (int) id));
        }
        all.add(r(13, false, 10));
        all.add(r(14, false, 20));
        all.add(r(15, false, 30));

        assertThat(ids(SimilarScorer.select(all))).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 15L, 14L, 13L);
    }

    @Test
    void 한쪽_전체가_3건_미만이면_있는_만큼만_넣는다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 12; id++) {
            all.add(r(id, false, 100 - (int) id));
        }
        all.add(r(13, true, 5));

        assertThat(ids(SimilarScorer.select(all))).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 13L);
    }

    @Test
    void 같은_입력이면_입력_순서가_달라도_같은_후보와_순서다() {
        List<Ranked> all = new ArrayList<>();
        for (long id = 1; id <= 15; id++) {
            all.add(r(id, id % 4 == 0, (int) (id % 5) * 10));
        }
        List<Ranked> reversed = new ArrayList<>(all);
        java.util.Collections.reverse(reversed);

        assertThat(SimilarScorer.select(reversed)).isEqualTo(SimilarScorer.select(all));
    }
}
