package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 비슷한 사례 유사도 점수: 큐도 DB도 모르는 순수 계산이라 경계값을 모두 확인한다.
class SimilarScorerTest {

    private static SimilarFacts facts(Set<String> tags, long damage, int count) {
        return new SimilarFacts(tags, BigDecimal.valueOf(damage), count);
    }

    private static int damage(long a, long b) {
        return SimilarScorer.score(facts(Set.of(), a, 1), facts(Set.of(), b, 1)).damage().score();
    }

    private static int count(int a, int b) {
        return SimilarScorer.score(facts(Set.of(), 100, a), facts(Set.of(), 100, b)).count().score();
    }

    private static SimilarScore.Tag tag(Set<String> a, Set<String> b) {
        return SimilarScorer.score(facts(a, 100, 1), facts(b, 100, 1)).tag();
    }

    @Test
    void 태그가_둘_다_없으면_70점이다() {
        assertThat(tag(Set.of(), Set.of()).score()).isEqualTo(70);
    }

    @Test
    void 태그가_한쪽만_있으면_0점이다() {
        assertThat(tag(Set.of("FT_NO_LOCK"), Set.of()).score()).isZero();
        assertThat(tag(Set.of(), Set.of("FT_NO_LOCK")).score()).isZero();
    }

    @Test
    void 태그가_같으면_70점이고_공통_코드만_나온다() {
        SimilarScore.Tag tag = tag(Set.of("B", "A"), Set.of("A", "B"));

        assertThat(tag.score()).isEqualTo(70);
        assertThat(tag.common()).containsExactly("A", "B");
        assertThat(tag.onlyCurrent()).isEmpty();
        assertThat(tag.onlyOther()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"1,2,35", "1,3,23", "2,3,47", "1,1,70", "3,4,53"})
    void Jaccard에_70을_곱해_소수점_첫째_자리에서_반올림한다(int common, int union, int expected) {
        // 공통 common개, 합집합 union개: 현재 사건에는 공통 + 나머지 절반, 상대에는 공통 + 나머지 절반을 나눠 준다.
        Set<String> current = new java.util.TreeSet<>();
        Set<String> other = new java.util.TreeSet<>();
        for (int i = 0; i < common; i++) {
            current.add("C" + i);
            other.add("C" + i);
        }
        for (int i = 0; i < union - common; i++) {
            (i % 2 == 0 ? current : other).add("X" + i);
        }

        assertThat(tag(current, other).score()).isEqualTo(expected);
    }

    @Test
    void 태그_차이는_현재_사건에만_있는_코드와_상대에만_있는_코드로_나뉜다() {
        SimilarScore.Tag tag = tag(Set.of("A", "B"), Set.of("B", "C"));

        assertThat(tag.common()).containsExactly("B");
        assertThat(tag.onlyCurrent()).containsExactly("A");
        assertThat(tag.onlyOther()).containsExactly("C");
        assertThat(tag.score()).isEqualTo(23);
    }

    @ParameterizedTest
    @CsvSource({
            "1000,1000,15", "1000,2000,15", "2000,1000,15", "1000,2001,8", "1000,5000,8", "5000,1000,8",
            "1000,5001,0", "1000,10000,0", "0,1000,0", "1000,0,0", "0,0,0"})
    void 피해액은_큰_값이_작은_값의_2배_이하면_15점_5배_이하면_8점_넘으면_0점이다(long a, long b, int expected) {
        assertThat(damage(a, b)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "1,1,15", "2,3,15", "4,9,15", "10,50,15",
            "1,2,7", "1,3,7", "3,4,7", "9,10,7", "2,4,7",
            "1,4,0", "1,10,0", "2,10,0", "3,10,0",
            "0,1,0", "1,0,0", "0,0,0"})
    void 이체_건수는_구간이_같으면_15점_이웃_구간이면_7점_그_밖은_0점이다(int a, int b, int expected) {
        assertThat(count(a, b)).isEqualTo(expected);
    }

    @Test
    void 합계는_항목_점수의_합이고_점수가_같은_입력에서는_항상_같다() {
        SimilarFacts current = facts(Set.of("A", "B"), 3_000_000, 2);
        SimilarFacts other = facts(Set.of("B", "C"), 1_000_000, 5);

        SimilarScore score = SimilarScorer.score(current, other);

        assertThat(score.total()).isEqualTo(score.tag().score() + score.damage().score() + score.count().score())
                .isEqualTo(23 + 8 + 7);
        assertThat(SimilarScorer.score(current, other)).isEqualTo(score);
        assertThat(score.damage().current()).isEqualByComparingTo("3000000");
        assertThat(score.damage().other()).isEqualByComparingTo("1000000");
        assertThat(score.count().current()).isEqualTo(2);
        assertThat(score.count().other()).isEqualTo(5);
    }

    @Test
    void 모두_같으면_100점이다() {
        SimilarFacts same = facts(Set.of("A"), 1_000_000, 3);

        assertThat(SimilarScorer.score(same, same).total()).isEqualTo(100);
    }
}
