package com.withwon.domain.incident;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * 사건 분류의 수단(피해자가 무엇을 했는가). 수법({@link FraudType})을 정하는 AI 작업과 따로, 이미 있는 태깅(TAGGING) 결과의 점검 항목 코드를 코드가 바꿔 보여 준다.
 * LLM에 다시 묻지 않는 것은 태깅과 같은 사실(링크를 눌렀는지, 앱을 깔았는지)을 두 번 판정하면 두 결과가 어긋날 수 있어서다.
 *
 * <p>한계: 태깅이 찾는 점검 항목에 없는 수단은 잡지 못한다(예: 현금을 직접 건네는 대면 편취). 점검 항목 FT_MALICIOUS_APP이 원격조정 앱도 함께 담아서
 * 악성 앱과 원격조정 앱을 구분하지 못한다. 원격 이체는 태깅이 아니라 접속 기록(bank_security_events)에서 나온다. 근거가 없는 태그는 쓰지 않는다(호출하는 쪽이 거른다).
 */
public enum FraudMethod {
    LINK("링크 클릭", "FT_SMISHING_LINK"),
    MALICIOUS_APP("악성 앱", "FT_MALICIOUS_APP"),
    INFO_GIVEN("정보 제공", "FT_GAVE_ID", "FT_GAVE_PERSONAL", "FT_GAVE_ACCOUNT_PW", "FT_GAVE_SECURITY", "FT_GAVE_OTHER"),
    DEVICE_GIVEN("기기 제공", "FT_GAVE_DEVICE"),
    SELF_TRANSFER("직접 이체", "EX_SELF_ORDER"),
    REMOTE_TRANSFER("원격 이체");

    private final String label;
    private final List<String> itemCodes;

    FraudMethod(String label, String... itemCodes) {
        this.label = label;
        this.itemCodes = List.of(itemCodes);
    }

    /** 담당자 화면에 보이는 한국어 이름 */
    public String label() {
        return label;
    }

    /** 이 수단으로 치는 점검 항목 코드(check_item.code) */
    public List<String> itemCodes() {
        return itemCodes;
    }

    /**
     * 점검 항목 코드들과 원격 접속 여부에서 수단을 만든다. 중복은 하나로 합치고 enum 선언 순서로 준다. 수단이 없는 코드는 무시한다.
     * 원격 이체는 항목 코드가 없어 remoteAccess로만 붙는다.
     */
    public static List<FraudMethod> of(Collection<String> codes, boolean remoteAccess) {
        return Arrays.stream(values())
                .filter(m -> m == REMOTE_TRANSFER ? remoteAccess : m.itemCodes.stream().anyMatch(codes::contains)).toList();
    }
}
