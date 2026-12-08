package com.withwon.domain.review;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * application_reviews에서 같은 대상의 검토 이력을 찾고 쌓는다. 대상은 review_data.targetId이다.
 * 사건과 review_type으로 행을 가져와 Java에서 targetId로 거른다(사건당 행이 적고, JSON 네이티브 쿼리를 피하려고).
 * CLASSIFICATION(서류 파일 id)과 DISCREPANCY(불일치 id)가 같이 쓴다.
 */
@Service
public class ReviewHistory {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** row와 review_data를 읽은 것 */
    public record Entry(ApplicationReview row, JsonNode data) {
    }

    private final ApplicationReviewRepository reviews;

    public ReviewHistory(ApplicationReviewRepository reviews) {
        this.reviews = reviews;
    }

    /** 대상마다 가장 최근 행. 키는 targetId */
    public Map<String, Entry> latestByTarget(long incidentId, String reviewType) {
        Map<String, Entry> latest = new LinkedHashMap<>();
        for (ApplicationReview row : reviews.findAllByIncidentIdAndReviewTypeOrderByIdAsc(incidentId, reviewType)) {
            JsonNode data = JSON.readTree(row.getReviewData());
            latest.put(data.path("targetId").stringValue(), new Entry(row, data));
        }
        return latest;
    }

    /** 대상의 가장 최근 행. 처음 검토하면 null */
    public Entry latest(long incidentId, String reviewType, String targetId) {
        return latestByTarget(incidentId, reviewType).get(targetId);
    }

    /**
     * 검토 행을 더한다. previous는 latest로 찾은 앞 행이고 처음이면 null이다. data 맨 앞에 targetId를 넣는다.
     * 직원이 결정한 시각(confirmed_at)은 지금이다.
     */
    public ApplicationReview record(long incidentId, long employeeId, String reviewType, String status, String reason,
            String targetId, Map<String, Object> data, Entry previous) {
        Map<String, Object> reviewData = new LinkedHashMap<>();
        reviewData.put("targetId", targetId);
        reviewData.putAll(data);
        return reviews.save(new ApplicationReview(incidentId, employeeId, reviewType, status,
                JSON.writeValueAsString(reviewData), reason, LocalDateTime.now(),
                previous == null ? null : previous.row().getId(),
                previous == null ? 1 : previous.row().getVersionNo() + 1));
    }
}
