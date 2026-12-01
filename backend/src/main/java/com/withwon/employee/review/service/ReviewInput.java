package com.withwon.employee.review.service;

import com.withwon.domain.review.ReviewRequestInvalidException;
import java.util.Arrays;

/** 종류별 검토 서비스가 같이 쓰는 요청 값 검사 */
final class ReviewInput {

    private ReviewInput() {
    }

    /** action 문자열을 그 종류의 enum으로 바꾼다. 허용되지 않은 값은 400 */
    static <E extends Enum<E>> E action(Class<E> type, String action) {
        return Arrays.stream(type.getEnumConstants()).filter(e -> e.name().equals(action)).findFirst()
                .orElseThrow(() -> new ReviewRequestInvalidException(
                        "허용되지 않는 action입니다: " + action + " (가능한 값: " + Arrays.toString(type.getEnumConstants()) + ")"));
    }

    static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ReviewRequestInvalidException("사유(reason)를 입력해야 합니다.");
        }
        return reason;
    }
}
