package com.withwon.employee.compensation.service;

import com.withwon.domain.review.ReviewHistory;
import java.util.LinkedHashMap;
import java.util.Map;

/** 자율배상 점검 결과(application_reviews, review_type COMPENSATION_CHECK)를 읽고 쓰는 규칙. 점검 조회, 저장, 계산 세 서비스가 같이 쓴다. */
final class CompensationCheckResults {

    static final String REVIEW_TYPE = "COMPENSATION_CHECK";

    private CompensationCheckResults() {
    }

    /** 사건 범위 항목은 "{itemCode}", 거래 범위 항목은 "{itemCode}-{incidentTransactionId}" */
    static String targetId(String itemCode, Long incidentTransactionId) {
        return incidentTransactionId == null ? itemCode : itemCode + "-" + incidentTransactionId;
    }

    /** 대상별 가장 최근 담당자 결과. 키는 targetId. 호출한 쪽이 저장하면서 고칠 수 있게 수정 가능한 맵이다. */
    static Map<String, CompJudgeService.Status> latest(ReviewHistory history, long incidentId) {
        Map<String, CompJudgeService.Status> result = new LinkedHashMap<>();
        history.latestByTarget(incidentId, REVIEW_TYPE)
                .forEach((targetId, entry) -> result.put(targetId,
                        CompJudgeService.Status.valueOf(entry.data().path("employeeResult").stringValue())));
        return result;
    }
}
