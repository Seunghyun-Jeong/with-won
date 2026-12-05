package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 현재 사건과 다른 사건의 유사도 점수(100점). 큐도 DB도 모르는 순수 계산이라 같은 입력이면 같은 점수이고 항목마다 이유를 말할 수 있다.
 * 점수는 AI가 내지 않는다(정리는 AI가, 규칙과 계산은 코드가 한다).
 *
 * <ul>
 * <li>태그 70점: 서로 다른 점검 항목 코드 집합의 Jaccard(공통 수 / 합친 수) x 70. 둘 다 태그가 없으면 70점(둘 다 해당 행위 없음).</li>
 * <li>피해액 15점: 큰 금액 / 작은 금액이 2 이하 15점, 5 이하 8점, 그 밖 0점. 한쪽이라도 0원이면 0점.</li>
 * <li>이체 건수 15점: 구간(1건, 2~3건, 4~9건, 10건 이상)이 같으면 15점, 이웃 구간이면 7점, 그 밖 0점. 한쪽이라도 0건이면 구간이 없어 0점.</li>
 * </ul>
 *
 * <p>채널(MOBILE 등)은 점수에 넣지 않는다. 과거 사건이 거의 모두 MOBILE이라 사건을 가르지 못한다.
 * 항목 점수는 각각 소수점 첫째 자리에서 반올림(HALF_UP)한 정수이고 합계는 그 정수들의 합이다. 비율은 곱셈 비교와 정수 나눗셈으로만 계산해 float와 double을 쓰지 않는다.
 */
public final class SimilarScorer {

    static final int TAG_POINTS = 70;
    static final int DAMAGE_POINTS = 15;
    static final int COUNT_POINTS = 15;
    private static final int DAMAGE_NEAR_POINTS = 8;
    private static final int COUNT_NEIGHBOR_POINTS = 7;

    private SimilarScorer() {
    }

    public static SimilarScore score(SimilarFacts current, SimilarFacts other) {
        SimilarScore.Tag tag = tag(current.tagCodes(), other.tagCodes());
        SimilarScore.Damage damage = new SimilarScore.Damage(damagePoints(current.damage(), other.damage()),
                current.damage(), other.damage());
        SimilarScore.Count count = new SimilarScore.Count(countPoints(current.txCount(), other.txCount()),
                current.txCount(), other.txCount());
        return new SimilarScore(tag.score() + damage.score() + count.score(), tag, damage, count);
    }

    private static SimilarScore.Tag tag(Set<String> current, Set<String> other) {
        TreeSet<String> common = new TreeSet<>(current);
        common.retainAll(other);
        TreeSet<String> onlyCurrent = new TreeSet<>(current);
        onlyCurrent.removeAll(other);
        TreeSet<String> onlyOther = new TreeSet<>(other);
        onlyOther.removeAll(current);
        int union = common.size() + onlyCurrent.size() + onlyOther.size();
        int score = union == 0 ? TAG_POINTS
                : BigDecimal.valueOf((long) TAG_POINTS * common.size()).divide(BigDecimal.valueOf(union), 0, RoundingMode.HALF_UP).intValueExact();
        return new SimilarScore.Tag(score, List.copyOf(common), List.copyOf(onlyCurrent), List.copyOf(onlyOther));
    }

    private static int damagePoints(BigDecimal current, BigDecimal other) {
        if (current.signum() <= 0 || other.signum() <= 0) {
            return 0;
        }
        BigDecimal large = current.max(other);
        BigDecimal small = current.min(other);
        if (large.compareTo(small.multiply(BigDecimal.valueOf(2))) <= 0) {
            return DAMAGE_POINTS;
        }
        return large.compareTo(small.multiply(BigDecimal.valueOf(5))) <= 0 ? DAMAGE_NEAR_POINTS : 0;
    }

    private static int countPoints(int current, int other) {
        if (current <= 0 || other <= 0) {
            return 0;
        }
        int gap = Math.abs(bucket(current) - bucket(other));
        return gap == 0 ? COUNT_POINTS : gap == 1 ? COUNT_NEIGHBOR_POINTS : 0;
    }

    private static int bucket(int count) {
        return count == 1 ? 0 : count <= 3 ? 1 : count <= 9 ? 2 : 3;
    }
}
