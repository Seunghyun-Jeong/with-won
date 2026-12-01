package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * 저장된 서류 점검 결과(DOC_CHECK analysis_data) 서류 하나. evidenceVersionId는 점검한 서류 버전이다.
 * Issue.text는 표시 텍스트(displayText), evidence는 저장된 근거 JSON 배열 그대로다(ClassifySuggestion과 같은 이유).
 */
public record DocumentCheck(long evidenceVersionId, boolean needsSupplement, List<Issue> issues) {

    public record Issue(String text, String status, String evidence) {
    }
}
