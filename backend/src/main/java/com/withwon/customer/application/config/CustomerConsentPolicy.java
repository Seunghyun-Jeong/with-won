package com.withwon.customer.application.config;

import java.util.List;

public record CustomerConsentPolicy(String consentType, String consentVersion, String content) {
    public static final String PRIVACY = "PRIVACY";
    public static final String EXTERNAL_AI = "EXTERNAL_AI";
    public static final String SUBMISSION = "SUBMISSION";

    public static final List<CustomerConsentPolicy> FORMS = List.of(
            new CustomerConsentPolicy(PRIVACY, "2026-12-03-v1",
                    "모의 피해구제 신청서 작성 및 처리를 위해 신청인, 연락처, 거래와 증빙 정보를 수집·이용합니다."),
            new CustomerConsentPolicy(EXTERNAL_AI, "2026-12-03-v1",
                    "제출 서류의 내용을 확인하기 위해 외부 OCR 등을 사용할 수 있습니다. 이 서비스는 시연용으로 가상 자료만 처리합니다."),
            new CustomerConsentPolicy(SUBMISSION, "2026-12-03-v1",
                    "신청서와 증빙을 확인했습니다. 입력한 내용으로 WithWon 모의 피해구제 신청을 제출하는 데 동의합니다."));

    public static CustomerConsentPolicy require(String type, String version) {
        return FORMS.stream().filter(item -> item.consentType().equals(type) && item.consentVersion().equals(version))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Unsupported consent version."));
    }
}
