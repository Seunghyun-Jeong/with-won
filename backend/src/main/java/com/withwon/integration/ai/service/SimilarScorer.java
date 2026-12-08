package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 현재 사건과 다른 사건의 유사도 점수(100점)와, 그 점수로 AI에게 넘길 후보를 넓게 추리는 규칙. 큐도 DB도 모르는 순수 계산이라 같은 입력이면 같은 점수와
 * 같은 후보 순서이고 항목마다 이유를 말할 수 있다. 점수는 AI가 내지 않는다(정리는 AI가, 규칙과 계산은 코드가 한다).
 * 점수는 후보를 넓게 추리는 데만 쓴다. 어느 사례가 비슷한지는 AI가 후보 안에서 흐름을 보고 고르고, 결정은 담당자가 한다.
 *
 * <ul>
 * <li>판정 40점: 해당(APPLIES)인 과실과 제외 사유 항목 코드 집합의 Jaccard(공통 수 / 합친 수) x 40. 둘 다 비면 40점(둘 다 해당 항목 없음).
 * 같은 행위를 했는데 결정이 갈린 사건을 가르는 것은 태그가 아니라 판정이라 가장 크게 둔다.</li>
 * <li>태그 30점: 서로 다른 태깅 코드 집합의 Jaccard x 30. 둘 다 없으면 30점.</li>
 * <li>수법 20점: 사건 분류의 수법(FraudType)이 같으면 20점. 한쪽이라도 결과가 없으면 같다고 볼 수 없어 0점.</li>
 * <li>피해액 10점: 큰 금액 / 작은 금액이 2 이하 10점, 5 이하 5점, 그 밖 0점. 한쪽이라도 0원이면 0점.</li>
 * </ul>
 *
 * <p>이체 건수와 채널은 점수에 넣지 않는다. 건수는 흐름을 가르지 못하고, 채널은 과거 사건이 거의 모두 MOBILE이다.
 * 항목 점수는 각각 소수점 첫째 자리에서 반올림(HALF_UP)한 정수이고 합계는 그 정수들의 합이다. 비율은 곱셈 비교와 정수 나눗셈으로만 계산해 float와 double을 쓰지 않는다.
 *
 * <p>후보 추리기({@link #select})는 점수 상위 {@value #CANDIDATE_SIZE}건이되 지급과 반려가 각각 {@value #MIN_PER_DECISION}건 이상 들어가게 한다.
 * 점수만 보면 한 결정 쪽으로 쏠려 "비슷한데 결정이 갈린 사례"를 AI가 고를 수 없기 때문이다.
 */
public final class SimilarScorer {

    public static final int CANDIDATE_SIZE = 10;
    public static final int MIN_PER_DECISION = 3;
    static final int ITEM_POINTS = 40;
    static final int TAG_POINTS = 30;
    static final int FRAUD_POINTS = 20;
    static final int DAMAGE_POINTS = 10;
    private static final int DAMAGE_NEAR_POINTS = 5;

    private SimilarScorer() {
    }

    public static SimilarScore score(SimilarFacts current, SimilarFacts other) {
        SimilarScore.CodeSet items = codeSet(current.itemCodes(), other.itemCodes(), ITEM_POINTS);
        SimilarScore.CodeSet tag = codeSet(current.tagCodes(), other.tagCodes(), TAG_POINTS);
        SimilarScore.Fraud fraud = new SimilarScore.Fraud(
                current.fraudType() != null && current.fraudType() == other.fraudType() ? FRAUD_POINTS : 0,
                current.fraudType(), other.fraudType());
        SimilarScore.Damage damage = new SimilarScore.Damage(damagePoints(current.damage(), other.damage()),
                current.damage(), other.damage());
        return new SimilarScore(items.score() + tag.score() + fraud.score() + damage.score(), items, tag, fraud, damage);
    }

    private static SimilarScore.CodeSet codeSet(Set<String> current, Set<String> other, int points) {
        TreeSet<String> common = new TreeSet<>(current);
        common.retainAll(other);
        TreeSet<String> onlyCurrent = new TreeSet<>(current);
        onlyCurrent.removeAll(other);
        TreeSet<String> onlyOther = new TreeSet<>(other);
        onlyOther.removeAll(current);
        int union = common.size() + onlyCurrent.size() + onlyOther.size();
        int score = union == 0 ? points
                : BigDecimal.valueOf((long) points * common.size()).divide(BigDecimal.valueOf(union), 0, RoundingMode.HALF_UP).intValueExact();
        return new SimilarScore.CodeSet(score, List.copyOf(common), List.copyOf(onlyCurrent), List.copyOf(onlyOther));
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

    /** 점수를 낸 사건 하나. approved는 자율배상 결정이 지급(APPROVED)이면 true, 반려면 false다. */
    public record Ranked(long incidentId, boolean approved, int score) {
    }

    private static final Comparator<Ranked> ORDER = Comparator.comparingInt(Ranked::score).reversed()
            .thenComparingLong(Ranked::incidentId);

    /**
     * 점수 내림차순(같으면 사건 id 오름차순) 상위 {@value #CANDIDATE_SIZE}건. 지급이나 반려가 {@value #MIN_PER_DECISION}건보다 적으면
     * 10건 밖에서 그쪽 최고점부터 끌어오고, 넘치는 쪽의 최저점을 뺀다. 한쪽 전체가 {@value #MIN_PER_DECISION}건 미만이면 있는 만큼만 넣는다.
     * 결과는 다시 점수 순이다.
     */
    public static List<Ranked> select(List<Ranked> all) {
        List<Ranked> sorted = all.stream().sorted(ORDER).toList();
        List<Ranked> picked = new ArrayList<>(sorted.subList(0, Math.min(CANDIDATE_SIZE, sorted.size())));
        List<Ranked> rest = new ArrayList<>(sorted.subList(picked.size(), sorted.size()));
        for (boolean approved : new boolean[] {true, false}) {
            while (count(picked, approved) < MIN_PER_DECISION) {
                Ranked pull = rest.stream().filter(r -> r.approved() == approved).findFirst().orElse(null);
                if (pull == null) {
                    break;
                }
                rest.remove(pull);
                picked.add(pull);
                // 반대쪽은 10건 중 7건 이상이라 3건 아래로 내려갈 수 없다.
                picked.stream().filter(r -> r.approved() != approved).max(ORDER).ifPresent(picked::remove);
            }
        }
        picked.sort(ORDER);
        return List.copyOf(picked);
    }

    private static long count(List<Ranked> list, boolean approved) {
        return list.stream().filter(r -> r.approved() == approved).count();
    }
}
