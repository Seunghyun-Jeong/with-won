package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.PrecheckStatus;
import java.util.List;

/**
 * 업로드 서류 사전 점검 조회 응답(피해-27). 대상은 서류 파일마다 최신 버전 중 필수 서류(신분증, 신청서, 확인원)다.
 * 서류마다의 canProceed는 점검 상태(PrecheckStatus)가 넘어갈 수 있고 고객이 서류 내용을 확인했을 때(confirmation이 null이 아닐 때)만 true다. 확인했는데도 고객 정보나 고른 거래와 다르면(CONFIRMED_MISMATCH) false다.
 * 전체 canProceed는 필수 서류 종류가 모두 있고 서류마다 true일 때만 true다.
 * fields는 서류에서 읽은 칸(못 읽은 값은 null)이고, confirmation은 고객이 확인한 값이며 확인하지 않았으면 null이다.
 */
public record UploadPrecheckReport(boolean externalAiConsented, boolean canProceed, List<Item> evidences) {
    public record Item(Long evidenceFileId, Long evidenceVersionId, String documentType, PrecheckStatus status,
            boolean canProceed, List<PrecheckMessage> reasons, List<PrecheckMessage> notices,
            List<ConfirmationField> fields, CustomerConfirmation confirmation) {
    }
}
