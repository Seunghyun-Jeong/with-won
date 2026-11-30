package com.withwon.domain.ai;

/** ai_jobs.error_code. reason은 담당자 화면에 보일 이유다(evidence_versions.extraction_error에 "텍스트 추출 실패: 이유"로 들어감). */
public enum JobError {
    UNSUPPORTED_FILE("지원하지 않는 파일 형식입니다(PDF, PNG, JPG만 지원)."),
    EMPTY_TEXT("추출된 텍스트가 없습니다."),
    READ_ERROR("텍스트 추출 중 오류가 발생했습니다."),
    LLM_FORMAT("다시 요청해도 AI 응답 형식이 올바르지 않습니다."),
    LLM_REFUSED("AI가 응답을 거절했습니다."),
    LLM_ERROR("AI 호출 중 오류가 발생했습니다."),
    /** 보유 정보 조회 실패처럼 위에 없는 예상하지 못한 오류. 예외 클래스와 메시지는 result_data의 error에 남는다. */
    INTERNAL_ERROR("분석 중 예상하지 못한 오류가 발생했습니다.");

    private final String reason;

    JobError(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
