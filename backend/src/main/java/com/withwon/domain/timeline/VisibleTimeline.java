package com.withwon.domain.timeline;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 타임라인 행들에서 지금 보이는 항목을 시간순으로 고른다. 조회(EMP-05)와 타임라인 검토(EMP-09)가 같은 목록을 본다.
 *
 * <p>수정할 때마다 새 행을 더하고 previous_event_id로 이전 행을 가리키므로(AI 행은 고치지 않음), 다른 행이 가리키지 않는 행이 체인의 끝이고 지금 보이는 행이다.
 * 제외한 항목도 excluded로 목록에 남는다.
 *
 * <p>정렬 컬럼이 없어 조회할 때 계산한다. AI 행은 id 순서가 TimelineService가 정한 순서이다(시각을 모르면 앞 항목의 시각을 빌려 정렬해 둔 것).
 * 그래서 AI 체인 첫 행의 유효 시각은 occurred_at, 없으면 id 순서상 앞 AI 행의 유효 시각, 그것도 없으면 null이다.
 * 체인 끝 행의 정렬 시각은 자기 occurred_at, 없으면 체인 첫 행의 유효 시각이다.
 * 순서는 (1) 정렬 시각이 null인 AI 체인(첫 행 id순), (2) 정렬 시각 오름차순이고 같으면 AI 체인이 먼저(첫 행 id순) 그다음 담당자가 추가한 체인(첫 행 id순),
 * (3) 시각 없이 추가한 담당자 체인(첫 행 id순)이다.
 */
public final class VisibleTimeline {

    /** aiOriginal은 체인 첫 행이 AI이고 끝 행과 다를 때의 그 첫 행(AI 원본). 없으면 null */
    public record Visible(TimelineEvent event, TimelineEvent aiOriginal) {
    }

    private record Chain(TimelineEvent root, TimelineEvent end, LocalDateTime sortTime) {

        boolean fromAi() {
            return TimelineEvent.SOURCE_AI.equals(root.getSourceType());
        }

        /** 0은 시각 모르는 AI 체인, 1은 시각 있는 체인, 2는 시각 없이 추가한 담당자 체인 */
        int group() {
            if (sortTime != null) {
                return 1;
            }
            return fromAi() ? 0 : 2;
        }
    }

    private static final Comparator<Chain> ORDER = Comparator.comparingInt(Chain::group)
            .thenComparing(Chain::sortTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(c -> c.fromAi() ? 0 : 1)
            .thenComparing(c -> c.root().getId());

    private VisibleTimeline() {
    }

    public static List<Visible> of(List<TimelineEvent> rows) {
        List<TimelineEvent> byId = rows.stream().sorted(Comparator.comparing(TimelineEvent::getId)).toList();
        Map<Long, TimelineEvent> rowById = new HashMap<>();
        Set<Long> replaced = new HashSet<>();
        byId.forEach(r -> {
            rowById.put(r.getId(), r);
            if (r.getPreviousEventId() != null) {
                replaced.add(r.getPreviousEventId());
            }
        });

        Map<Long, LocalDateTime> rootTime = new HashMap<>();
        LocalDateTime lastAiTime = null;
        for (TimelineEvent row : byId) {
            if (TimelineEvent.SOURCE_AI.equals(row.getSourceType())) {
                lastAiTime = row.getOccurredAt() != null ? row.getOccurredAt() : lastAiTime;
                rootTime.put(row.getId(), lastAiTime);
            } else if (row.getPreviousEventId() == null) {
                rootTime.put(row.getId(), row.getOccurredAt());
            }
        }

        List<Chain> chains = new ArrayList<>();
        for (TimelineEvent end : byId) {
            if (replaced.contains(end.getId())) {
                continue;
            }
            TimelineEvent root = end;
            while (root.getPreviousEventId() != null) {
                root = rowById.get(root.getPreviousEventId());
            }
            LocalDateTime sortTime = end.getOccurredAt() != null ? end.getOccurredAt() : rootTime.get(root.getId());
            chains.add(new Chain(root, end, sortTime));
        }
        return chains.stream().sorted(ORDER).map(c -> new Visible(c.end(), c.fromAi() && c.root() != c.end() ? c.root() : null)).toList();
    }
}
