package com.withwon.domain.incident;

/**
 * 사건 분류의 수법(사기범이 어떻게 접근했는가). 금감원의 보이스피싱 유형 구분(기관 사칭형, 대출 빙자형, 메신저 피싱)을 따르고 스미싱을 더했다.
 * 과거 사건 시드(cases.json의 fraudType, PastCases), AI 사건 분류(FraudTypeService)의 응답 enum, 직원 웹 화면의 한국어 이름이 모두 이 값 하나를 쓴다.
 * 수단(악성 앱, 링크 등)은 수법과 따로 {@link FraudMethod}가 정한다.
 */
public enum FraudType {
    AGENCY_IMPERSONATION("기관 사칭"),
    FAMILY_IMPERSONATION("가족·지인 사칭"),
    LOAN_SCAM("대출 빙자"),
    SMISHING("스미싱"),
    OTHER("기타");

    private final String label;

    FraudType(String label) {
        this.label = label;
    }

    /** 담당자 화면에 보이는 한국어 이름 */
    public String label() {
        return label;
    }
}
