package com.withwon.domain.application;

/**
 * application_consents.consent_type 값 목록과 각 동의의 현재 버전, 문구. 그 사건에 해당 종류의 행이 있으면 동의한 것이다.
 * 개인정보 동의는 PRIVACY_CONSENT 서류 업로드로 받으므로 여기에 없다. 화면에 보이는 문구(CUS-07)와 저장하는 문구(CUS-08)가 같도록 한 곳에서 낸다.
 */
public enum ConsentType {
    /** 서류 원본을 외부 AI(CLOVA OCR)로 보내는 것에 동의(피해-4) */
    EXTERNAL_AI("v1", "제출한 서류 원본을 글자 읽기(OCR)와 음성 인식을 위해 외부 AI 서비스(NAVER CLOVA)로 보내는 것에 동의합니다.");

    private final String policyVersion;
    private final String policyText;

    ConsentType(String policyVersion, String policyText) {
        this.policyVersion = policyVersion;
        this.policyText = policyText;
    }

    public String getPolicyVersion() {
        return policyVersion;
    }

    public String getPolicyText() {
        return policyText;
    }
}
