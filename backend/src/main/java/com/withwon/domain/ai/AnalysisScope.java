package com.withwon.domain.ai;

/** 담당자가 재분석을 요청할 때 고르는 서류 범위(직원-22, EMP-06 scope). 시트 직원-22의 '타임라인 범위'는 scope가 아니라 jobType=TIMELINE으로 받는다. */
public enum AnalysisScope {
    /** 사건의 서류 파일마다 최신 버전 전부. 자동 분석과 같은 서류 고르기다. */
    CASE,
    /** 담당자가 고른 서류 버전만 */
    EVIDENCE
}
