package com.withwon.domain.application;

/**
 * application_consents.consent_type 값 목록. 개인정보 동의는 고객 앱 동의(CUS-08)를 만들 때 더한다.
 * 그 사건에 해당 종류의 행이 있으면 동의한 것이다.
 */
public enum ConsentType {
    /** 서류 원본을 외부 AI(CLOVA OCR)로 보내는 것에 동의(피해-4) */
    EXTERNAL_AI
}
