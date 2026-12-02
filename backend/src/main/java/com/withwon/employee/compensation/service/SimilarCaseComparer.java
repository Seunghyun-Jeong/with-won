package com.withwon.employee.compensation.service;

import com.withwon.employee.compensation.service.CompJudgeService.Status;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 비슷한 사례 비교 ①: 고르기와 통계. DB를 모르는 순수 계산이다(읽기는 SimilarCaseReader).
 * 임베딩이나 LLM으로 고르지 않고, 확정된 점검 항목끼리 결과가 같은 비율로 코드가 고른다(정리는 AI가, 규칙과 계산은 코드가).
 *
 * <p>항목 단위로 모은다: 거래 범위 항목은 거래 수와 id가 사건마다 달라 줄끼리 맞출 수 없어서, 항목 코드마다 사건 단위 값 하나로 줄인다.
 * 줄 중 하나라도 APPLIES면 APPLIES, 모두 NOT_APPLIES면 NOT_APPLIES, 그 밖은 NEEDS_CHECK다.
 * 양쪽 다 확정(APPLIES, NOT_APPLIES)인 항목만 비교 항목이고, NEEDS_CHECK는 비교에서 뺀다. 비교 항목이 없는 후보는 뺀다.
 *
 * <p>그룹: 제외 사유에 해당하는 사건은 제외된 사례끼리만 비교한다. 이 사건은 판정 줄로 정한다(사건 범위 제외 항목이 해당이거나,
 * 모든 거래에 제외 항목이 하나 이상 해당이면 EXCLUDED). 과거 사건은 calculation_data.rejectKind가 EXCLUDED인지로 정한다.
 * GROSS_NEGLIGENCE(중과실)는 과실 항목으로 판정된 실제 결과라 NORMAL이고 배상 비율 0%를 그대로 통계에 센다.
 * 제외 사건의 rate는 NOT NULL 때문에 들어간 0이라 의미가 없어, 제외 그룹은 rate도 통계도 내지 않는다.
 */
public class SimilarCaseComparer {

    static final int TOP = 5;

    public enum Group { NORMAL, EXCLUDED }

    /** 점검 결과 한 줄에서 비교에 쓰는 값. txId는 사건 범위 항목이면 null. */
    public record ItemLine(String itemCode, Long txId, Status status) {
    }

    /** rate는 제외 사건이면 의미 없는 0이다. rejectKind는 calculation_data 값(없으면 null). */
    public record Candidate(long incidentId, BigDecimal rate, String rejectKind, List<ItemLine> lines) {
    }

    public record Item(String code, String name, Status status) {
    }

    /** status는 이 사건, otherStatus는 비교한 사례의 값. */
    public record DiffItem(String code, String name, Status status, Status otherStatus) {
    }

    /** rate는 제외 그룹이면 null. matchRatio는 0~1(소수 넷째 자리). */
    public record CaseView(long incidentId, BigDecimal rate, String rejectKind, int matchedCount, int comparedCount,
                           BigDecimal matchRatio, List<Item> sameItems, List<DiffItem> differentItems) {
    }

    public record Stats(int count, BigDecimal median, BigDecimal min, BigDecimal max) {
    }

    public record Comparison(Group group, List<CaseView> cases, Stats stats) {
    }

    private static final Map<String, CheckItem> ITEMS = CheckItems.ALL.stream()
            .collect(Collectors.toMap(CheckItem::code, Function.identity()));

    public Comparison compare(List<ItemLine> subject, List<Candidate> candidates) {
        Group group = groupOf(subject);
        Map<String, Status> mine = collect(subject);

        List<Scored> scored = new ArrayList<>();
        for (Candidate c : candidates) {
            Group theirs = "EXCLUDED".equals(c.rejectKind()) ? Group.EXCLUDED : Group.NORMAL;
            if (theirs != group) {
                continue;
            }
            Scored s = score(mine, c, group);
            if (s != null) {
                scored.add(s);
            }
        }
        // 분수를 곱셈으로 견줘(a/b 대 c/d는 a*d 대 c*b) 소수 오차 없이 비율 순서를 정한다.
        scored.sort(Comparator
                .comparing((Scored s) -> s, (x, y) -> Integer.compare(y.matched * x.compared, x.matched * y.compared))
                .thenComparing((Scored s) -> s.compared, Comparator.reverseOrder())
                .thenComparingLong(s -> s.view.incidentId()));
        List<CaseView> top = scored.stream().limit(TOP).map(s -> s.view).toList();
        return new Comparison(group, top, group == Group.NORMAL ? stats(top) : null);
    }

    private record Scored(CaseView view, int matched, int compared) {
    }

    private Scored score(Map<String, Status> mine, Candidate c, Group group) {
        Map<String, Status> theirs = collect(c.lines());
        List<Item> same = new ArrayList<>();
        List<DiffItem> different = new ArrayList<>();
        for (var e : mine.entrySet()) {
            Status other = theirs.get(e.getKey());
            if (!confirmed(e.getValue()) || other == null || !confirmed(other)) {
                continue;
            }
            String name = ITEMS.get(e.getKey()).name();
            if (e.getValue() == other) {
                same.add(new Item(e.getKey(), name, e.getValue()));
            } else {
                different.add(new DiffItem(e.getKey(), name, e.getValue(), other));
            }
        }
        int compared = same.size() + different.size();
        if (compared == 0) {
            return null;
        }
        BigDecimal ratio = BigDecimal.valueOf(same.size()).divide(BigDecimal.valueOf(compared), 4, RoundingMode.HALF_UP);
        BigDecimal rate = group == Group.NORMAL ? c.rate() : null;
        if (group == Group.NORMAL && rate == null) {
            throw new IllegalStateException("일반 사례의 배상 비율이 없습니다. incidentId=" + c.incidentId());
        }
        return new Scored(new CaseView(c.incidentId(), rate, c.rejectKind(), same.size(), compared, ratio, same, different),
                same.size(), compared);
    }

    private static boolean confirmed(Status status) {
        return status != Status.NEEDS_CHECK;
    }

    /** 항목 코드마다 사건 단위 값 하나. 목록에 없는 코드는 예외(시트 사본과 DB가 어긋난 것). */
    private static Map<String, Status> collect(List<ItemLine> lines) {
        Map<String, List<Status>> byCode = new LinkedHashMap<>();
        for (ItemLine line : lines) {
            if (!ITEMS.containsKey(line.itemCode())) {
                throw new IllegalStateException("점검 항목 목록에 없는 코드입니다: " + line.itemCode());
            }
            byCode.computeIfAbsent(line.itemCode(), k -> new ArrayList<>()).add(line.status());
        }
        Map<String, Status> result = new LinkedHashMap<>();
        byCode.forEach((code, statuses) -> result.put(code, statuses.contains(Status.APPLIES) ? Status.APPLIES
                : statuses.stream().allMatch(s -> s == Status.NOT_APPLIES) ? Status.NOT_APPLIES : Status.NEEDS_CHECK));
        return result;
    }

    private static Group groupOf(List<ItemLine> lines) {
        // 목록에 없는 코드는 여기서 먼저 드러난다.
        collect(lines);
        boolean incidentExclusion = lines.stream().anyMatch(l -> l.txId() == null && l.status() == Status.APPLIES && isExclusion(l));
        if (incidentExclusion) {
            return Group.EXCLUDED;
        }
        Map<Long, Boolean> excludedByTx = new LinkedHashMap<>();
        for (ItemLine l : lines) {
            if (l.txId() != null) {
                excludedByTx.merge(l.txId(), l.status() == Status.APPLIES && isExclusion(l), Boolean::logicalOr);
            }
        }
        return !excludedByTx.isEmpty() && excludedByTx.values().stream().allMatch(b -> b) ? Group.EXCLUDED : Group.NORMAL;
    }

    private static boolean isExclusion(ItemLine line) {
        return ITEMS.get(line.itemCode()).kind() == CheckItem.Kind.EXCLUSION;
    }

    private static Stats stats(List<CaseView> top) {
        if (top.isEmpty()) {
            return null;
        }
        List<BigDecimal> rates = top.stream().map(CaseView::rate).sorted().toList();
        int n = rates.size();
        BigDecimal median = n % 2 == 1 ? rates.get(n / 2)
                : rates.get(n / 2 - 1).add(rates.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        return new Stats(n, median.setScale(2, RoundingMode.HALF_UP), rates.get(0), rates.get(n - 1));
    }
}
