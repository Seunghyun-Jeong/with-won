package com.withwon.employee.compensation.service;

import com.withwon.domain.review.ReviewHistory;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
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

    /**
     * 담당자가 저장한 적용 제외 항목이 해당이면 그 거래는 배상 대상이 아니다. 사건 범위 제외 항목이 해당이면 모든 거래가 제외다.
     * 비해당, 확인 필요, 저장 안 됨, 과실 항목은 제외가 아니다. 배상 대상 금액 계산과 예비심사 응답이 같이 쓴다.
     */
    static boolean isExcluded(Map<String, CompJudgeService.Status> latest, Long incidentTransactionId) {
        return CheckItems.ALL.stream()
                .filter(item -> item.kind() == CheckItem.Kind.EXCLUSION)
                .anyMatch(item -> latest.get(targetId(item.code(),
                        item.scope() == CheckItem.Scope.INCIDENT ? null : incidentTransactionId)) == CompJudgeService.Status.APPLIES);
    }
}
