package com.withwon.domain.ai;

/** ai_jobs.job_type */
public enum JobType {
    /** 서류 하나에서 텍스트를 추출하고(OCR, PDF 텍스트 레이어) 마스킹한다 */
    READ,
    /** 사건의 마스킹된 서류들로 타임라인을 만든다 */
    TIMELINE,
    /** 사건의 마스킹된 서류들로 요약과 확인 필요 항목을 만든다 */
    SUMMARY,
    /** 사건의 마스킹된 서류들을 서류마다 점검해 보완 이유를 찾는다 */
    DOC_CHECK,
    /** 사건의 마스킹된 서류들에서 점검 항목에 해당하는 행위를 찾아 태그를 붙인다 */
    TAGGING
}
