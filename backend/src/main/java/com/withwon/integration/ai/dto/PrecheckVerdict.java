package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckStatus;
import java.util.List;

/**
 * 사전 점검 판정(UploadPrecheckService). status는 PASSED나 BLOCKED이고, BLOCKED면 reasons가 있다. notices는 막지 않는 안내다.
 * PRECHECK 작업의 result_data에 이 모양 그대로 저장한다(표를 더하지 않음).
 * transfers는 코드가 놓쳐 LLM이 찾고 코드가 검증한 이체다(ConfirmationFields가 칸으로 붙인다). 옛 result_data에는 없어 null이면 빈 목록이다.
 */
public record PrecheckVerdict(PrecheckStatus status, List<PrecheckMessage> reasons, List<PrecheckMessage> notices,
        List<FoundTransfer> transfers) {

    public PrecheckVerdict {
        transfers = transfers == null ? List.of() : transfers;
    }

    public PrecheckVerdict(PrecheckStatus status, List<PrecheckMessage> reasons, List<PrecheckMessage> notices) {
        this(status, reasons, notices, List.of());
    }

    /** 장애로 점검하지 못함. 판정(UploadPrecheckService)과 조회(UploadPrecheckQueryService)가 같은 문구를 쓴다. */
    public static PrecheckVerdict unavailable() {
        return new PrecheckVerdict(PrecheckStatus.UNAVAILABLE, List.of(), List.of(new PrecheckMessage(
                PrecheckNotice.AUTO_CHECK_UNAVAILABLE.name(), "지금은 서류를 자동으로 점검하지 못했어요. 내용을 직접 확인한 뒤 다음 단계로 진행해 주세요. 담당자가 다시 확인해요.")));
    }
}
