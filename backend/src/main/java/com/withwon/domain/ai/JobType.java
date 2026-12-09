package com.withwon.domain.ai;

import java.util.List;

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
    TAGGING,
    /** 사건의 마스킹된 서류들로 사기 수법 하나를 정한다(사건 분류). 수단은 태깅 결과를 코드가 바꿔 보여 주므로 이 작업이 정하지 않는다. */
    FRAUD_TYPE,
    /** 서류 버전 하나의 마스킹된 글로 서류 종류(기타 증빙 EVIDENCE)를 제안한다. 읽기가 끝난 서류마다 따로 돌아 분석 작업(아래 ANALYSIS_TYPES)과 서로 기다리지 않는다. */
    CLASSIFY,
    /** 고객이 올린 서류 버전 하나(신청서, 확인원)가 올바른 서류인지 점검한다(피해-27). 다음 단계로 갈 수 있는지만 정하고 담당자 분석에는 섞이지 않는다. */
    PRECHECK,
    /** 코드가 추린 자율배상 결정 사건 후보 중 현재 사건과 흐름이 비슷한 3~5건을 고르고 이유와 차이점을 쓴다. 자율배상 사건은 판정에 쓰는 분석(요약, 태깅, 사건 분류)이 끝나면 자동으로 만들고, 판정 확정 뒤 후보가 바뀐 재실행은 담당자가 화면에서 요청한다. 분석 작업(아래 ANALYSIS_TYPES)과 재분석에는 섞이지 않는다. */
    SIMILAR;

    /** 사건의 서류들로 만드는 분석 작업 다섯(READ, CLASSIFY, PRECHECK는 서류 버전 하나 단위라 뺌). 응답과 작업 생성이 이 순서를 쓴다. */
    public static final List<JobType> ANALYSIS_TYPES = List.of(TIMELINE, SUMMARY, DOC_CHECK, TAGGING, FRAUD_TYPE);

    /** 담당자가 요청문과 함께 다시 만들 수 있는 작업(EMP-06). 서류 점검과 태깅은 요청문을 입력에 넣지 않는다. 보고서와 보완 초안은 그 기능을 만들 때 더한다. */
    public static final List<JobType> REANALYSIS_TYPES = List.of(TIMELINE, SUMMARY);
}
