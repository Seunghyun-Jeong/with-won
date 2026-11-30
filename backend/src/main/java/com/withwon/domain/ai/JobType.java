package com.withwon.domain.ai;

/** ai_jobs.job_type */
public enum JobType {
    /** 서류 하나에서 텍스트를 추출하고(OCR, PDF 텍스트 레이어) 마스킹한다 */
    READ,
    /** 사건의 마스킹된 서류들로 타임라인을 만든다 */
    TIMELINE
}
