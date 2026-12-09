package com.withwon.employee.compensation.service;

import com.withwon.domain.bank.BankSecurityEvent;
import com.withwon.employee.compensation.service.CompJudgeService.AccessRecord;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 보안 이벤트(bank_security_events)를 거래별 접속 기록({@link AccessRecord})으로 바꾼다. DB 없이 테스트한다.
 * 결과 맵에 없는 거래는 접속 기록이 없는 것이니 쓰는 쪽이 {@link AccessRecord#UNKNOWN}으로 본다.
 */
public final class AccessRecords {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> ACCESS_TYPES = Set.of("LOGIN", "DEVICE");

    private AccessRecords() {
    }

    /**
     * LOGIN, DEVICE 행만 본다. event_data의 newDevice나 remoteApp이 true인 행이 거래에 하나라도 있으면 REMOTE_OR_NEW_DEVICE, 행은 있는데 모두 아니면 NONE이다.
     * transaction_id가 없는 행은 어느 거래의 기록인지 몰라 쓰지 않는다. 깨진 JSON은 예외로 드러난다.
     */
    public static Map<Long, AccessRecord> byTransaction(List<BankSecurityEvent> events) {
        Map<Long, AccessRecord> result = new HashMap<>();
        for (BankSecurityEvent event : events) {
            if (!ACCESS_TYPES.contains(event.getEventType()) || event.getTransactionId() == null) {
                continue;
            }
            JsonNode data = JSON.readTree(event.getEventData());
            AccessRecord record = data.path("newDevice").asBoolean(false) || data.path("remoteApp").asBoolean(false)
                    ? AccessRecord.REMOTE_OR_NEW_DEVICE : AccessRecord.NONE;
            result.merge(event.getTransactionId(), record,
                    (a, b) -> a == AccessRecord.REMOTE_OR_NEW_DEVICE || b == AccessRecord.REMOTE_OR_NEW_DEVICE
                            ? AccessRecord.REMOTE_OR_NEW_DEVICE : AccessRecord.NONE);
        }
        return result;
    }
}
