package com.withwon.customer.application.config;

import java.util.List;

public record CustomerConsentPolicy(String consentType, String consentVersion, String content) {
    public static final String PRIVACY = "PRIVACY";
    public static final String EXTERNAL_AI = "EXTERNAL_AI";
    public static final String EXTERNAL_AI_VERSION = "2026-12-03-v2";
    public static final String SUBMISSION = "SUBMISSION";
    private static final CustomerConsentPolicy PREVIOUS_SUBMISSION = new CustomerConsentPolicy(SUBMISSION, "2026-12-03-v1",
            "신청서와 증빙을 확인했습니다. 입력한 내용으로 WithWon 모의 피해구제 신청을 제출하는 데 동의합니다.");

    public static final List<CustomerConsentPolicy> FORMS = List.of(
            new CustomerConsentPolicy(PRIVACY, "2026-12-03-v1",
                    "모의 피해구제 신청서 작성 및 처리를 위해 신청인, 연락처, 거래와 증빙 정보를 수집·이용합니다."),
            new CustomerConsentPolicy(EXTERNAL_AI, EXTERNAL_AI_VERSION,
                    "제출 서류를 사전 점검하기 위해 CLOVA OCR로 글자를 읽고, 개인정보를 가린 텍스트를 Anthropic Claude로 확인할 수 있습니다. 이 시연 서비스에는 가상 자료만 첨부해 주세요."),
            new CustomerConsentPolicy(SUBMISSION, "2026-12-07-v2",
                    "입력한 내용과 첨부한 서류로 WithWon 모의 피해구제 신청을 제출하는 데 동의합니다."));

    public static CustomerConsentPolicy require(String type, String version) {
        if (PREVIOUS_SUBMISSION.consentType().equals(type) && PREVIOUS_SUBMISSION.consentVersion().equals(version)) {
            return PREVIOUS_SUBMISSION;
        }
        return FORMS.stream().filter(item -> item.consentType().equals(type) && item.consentVersion().equals(version))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Unsupported consent version."));
    }
}
