package com.withwon.employee.analysis.controller;

import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.JobType;

/**
 * AI 작업 상태 조회 응답(직원-22, 명세 EMP-07). 실패한 작업도 HTTP 200으로 상태와 failureReason을 준다.
 * result는 끝난 분석 작업(TIMELINE, SUMMARY 등)과 분류 작업(CLASSIFY, 건너뛴 것은 제외)이면 만들어진 결과 버전이고 그 밖에는 null이다.
 */
public record AiJobStatusResponse(long jobId, JobType jobType, JobStatus jobStatus, Result result, String failureReason) {

    public record Result(long analysisVersionId) {
    }
}
