package com.withwon.domain.ai;

/** 사건 목록에 보여 주는 AI 분석 상태. 분석 작업 다섯 종류(JobType.ANALYSIS_TYPES)를 묶은 값이라 DB 컬럼은 없다. */
public enum AnalysisStatus {
    PENDING, RUNNING, DONE, FAILED
}
