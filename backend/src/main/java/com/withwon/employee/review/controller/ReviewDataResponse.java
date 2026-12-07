package com.withwon.employee.review.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.withwon.employee.transaction.controller.ConfirmedTransactionResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 검수 화면 자료 응답(명세 EMP-11). section별 필드를 한 응답에 두는 명세 모양이다. 요청한 section의 필드만 채우고 나머지 목록은 빈 목록, confirmedDamageAmount는 null이다.
 * 서류 구역(EVIDENCE)은 evidenceFiles, classifications, documentChecks, 거래 구역(TRANSACTION)은 availableTransactions, confirmedTransactions, confirmedDamageAmount다.
 * 거래 구역의 matches(직원-27 대조)는 입력(ClaimedTransfer)이 없어, startDate, endDate, page, size는 모의 원장이라 고객당 거래가 몇 건뿐이어서 넣지 않았다.
 * confirmedTransactions는 EMP-21 응답과 같은 것이다. 나머지 명세 필드는 그 기능을 만들 때 더한다.
 * 분류 결과는 AI 제안이다. 서류의 실제 종류는 evidenceFiles의 documentType이고, 담당자가 확정했으면(classificationSource가 EMPLOYEE) decided가 true다.
 * documentChecks는 AI 서류 점검(직원-24) 결과로 점검한 서류 파일마다 하나다. outdated는 점검한 서류 버전이 최신이 아니거나 더 새 점검 작업이 결과를 못 냈다는 뜻이다.
 * evidence는 저장된 근거 JSON(evidenceVersionId, seq, quote, verified)을 그대로 내보낸다. JSON 구조의 주인이 AnalysisRows라 다시 정의하지 않는다.
 */
public record ReviewDataResponse(List<EvidenceFileItem> evidenceFiles, List<Classification> classifications,
                                 List<DocumentCheckItem> documentChecks,
                                 List<AvailableTransaction> availableTransactions,
                                 List<ConfirmedTransactionResponse> confirmedTransactions, BigDecimal confirmedDamageAmount) {

    /** reviewStatus는 이 사건의 검토 상태(PENDING 고객이 고름, CONFIRMED, REJECTED)이고 행이 없으면 null이다. reservedByOtherIncident는 다른 사건이 이 거래를 확정했다는 뜻이다. */
    public record AvailableTransaction(long transactionId, BigDecimal amount, LocalDateTime occurredAt, String counterpartyBank,
                                       String counterpartyAccount, String reviewStatus, boolean reservedByOtherIncident) {
    }

    /**
     * evidenceVersionId는 그 서류 파일의 가장 최근 버전이다. customerConfirmation은 고객이 그 버전의 내용을 확인한 결과이고 확인하지 않았으면 null이다.
     */
    public record EvidenceFileItem(long evidenceFileId, String documentType, String classificationSource, long evidenceVersionId,
            String fileName, String mimeType, CustomerConfirmation customerConfirmation) {
    }

    /** 고객이 확인한 값(진술). edited인 칸은 고객이 고치거나 채운 것이라 ocrValue(서류 원본에서 읽은 값, 못 읽었으면 null)와 대조해 본다. */
    public record CustomerConfirmation(LocalDateTime confirmedAt, List<ConfirmedField> fields) {
    }

    public record ConfirmedField(String key, String label, String value, boolean edited, String ocrValue) {
    }

    public record Classification(long evidenceFileId, long evidenceVersionId, long analysisVersionId, String suggestedType,
                                 String reason, String status, @JsonRawValue String evidence, boolean decided) {
    }

    /** evidenceVersionId는 점검한 서류 버전이고 analysisVersionId는 점검 결과 행이다. */
    public record DocumentCheckItem(long evidenceFileId, long evidenceVersionId, long analysisVersionId, boolean needsSupplement,
                                    List<DocumentIssue> issues, boolean outdated) {
    }

    public record DocumentIssue(String text, String status, @JsonRawValue String evidence) {
    }
}
