package com.withwon.integration.ai.service;

import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationEvidenceExtractorTest {
    @Test
    void selectsOnlyTheExplicitlyUnauthorizedTransfer() {
        var directed = new Transfer("2026-11-18T14:20", "우리은행", "123-456", "", 2_000_000);
        var unauthorized = new Transfer("2026-11-18T15:10", "우리은행", "789-012", "", 4_000_000);
        String narrative = "문자로 받은 링크를 눌러 앱을 설치했습니다. "
                + "200만원을 직접 이체했고, 이후 제가 하지 않은 400만원 이체가 빠져나갔습니다.";

        assertEquals(List.of(unauthorized), ApplicationEvidenceExtractor.unauthorized(List.of(directed, unauthorized), narrative));
        assertTrue(ApplicationEvidenceExtractor.recognizedAt(narrative).isBlank());
    }

    @Test
    void leavesTheTransferUnclassifiedWhenTheEvidenceIsAmbiguousOrContradictsItself() {
        var first = new Transfer("2026-11-18T14:20", "우리은행", "123-456", "", 4_000_000);
        var second = new Transfer("2026-11-18T15:10", "우리은행", "789-012", "", 4_000_000);
        String denied = "제가 하지 않은 400만원 이체가 빠져나갔습니다.";

        assertTrue(ApplicationEvidenceExtractor.unauthorized(List.of(first, second), denied).isEmpty());
        assertTrue(ApplicationEvidenceExtractor.unauthorized(List.of(first), denied, "400만원을 직접 이체했습니다.").isEmpty());
        assertTrue(ApplicationEvidenceExtractor.unauthorized(List.of(first), denied, "400만원 거래를 승인했습니다.").isEmpty());
    }

    @Test
    void combinesTransactionsFromSeparatePhotosOfTheSameApplication() {
        var direct = new Transfer("2026-11-18T14:20", "우리은행", "123-456", "", 2_000_000);
        var unauthorized = new Transfer("2026-11-18T15:10", "우리은행", "789-012", "", 4_000_000);
        var first = relief("제가 200만원을 직접 이체했고,", direct);
        var second = relief("이후 피해자가 실행하지 않았던\n400만원이 이체됐습니다.", unauthorized);
        var combined = ApplicationEvidenceExtractor.combineReliefPages(List.of(first, second, first));

        assertEquals(List.of(direct, unauthorized), combined.transfers());
        assertEquals(List.of(unauthorized), ApplicationEvidenceExtractor.unauthorized(combined.transfers(), combined.narrative()));
    }

    @Test
    void usesOnlyIndividualTransfersFromTheSameDebitAccountInThePoliceReport() {
        var direct = new Transfer("2026-11-18T14:20", "우리은행", "123-456", "", 2_000_000);
        var firstPage = relief("제가 200만원을 직접 이체했습니다.", direct);
        var police = ApplicationEvidenceExtractor.police(FormLines.police("사건 접수 번호 경찰서 2026-12345",
                "(신 고 내 용) 우리은행 계좌(111-222-333)에서 국민은행 222-4444(예금주 연습용)로 400만원이 이체됐어요.",
                "피해자 모르게 400만원이 이체됐어요."));

        // The form parser records the amount when the written entry is in won with digits.
        assertTrue(ApplicationEvidenceExtractor.policeTransfersFor(firstPage, police).isEmpty());
        var filledReport = ApplicationEvidenceExtractor.police(FormLines.police("사건 접수 번호 예시경찰서 2026-12345",
                "(신 고 내 용) 우리은행 계좌(111-222-333)에서 국민은행 222-4444(예금주 연습용)로 4,000,000원.",
                "신한은행 888-9999(예금주 예시인)로 2회 합계 5,000,000원 이체.", "피해자 모르게 400만원이 이체됐어요."));
        var supplemented = ApplicationEvidenceExtractor.policeTransfersFor(firstPage, filledReport);
        var unauthorized = new Transfer("", "국민은행", "222-4444", "연습용", 4_000_000);
        assertEquals(List.of(unauthorized), supplemented);
        assertEquals(List.of(unauthorized), ApplicationEvidenceExtractor.unauthorized(
                ApplicationEvidenceExtractor.mergeTransfers(firstPage.transfers(), supplemented), firstPage.narrative(), filledReport.narrative()));

        var differentAccount = new Police(filledReport.agency(), filledReport.reportDate(), filledReport.reportNumber(),
                filledReport.narrative(), "999-888-777", filledReport.singleTransfers());
        assertTrue(ApplicationEvidenceExtractor.policeTransfersFor(firstPage, differentAccount).isEmpty());
    }

    @Test
    void extractsSecondIndividualPoliceTransferAfterPeriod() {
        var police = ApplicationEvidenceExtractor.police(FormLines.police("접수번호 예시경찰서 2026-12345", "(신고내용)",
                "우리은행 계좌(111-222-333)에서 국민은행 222-4444(예금주 연습용)로 4,000,000원.",
                "신한은행 888-9999(예금주 예시인)로 6,000,000원 이체."));
        assertEquals(List.of(4_000_000L, 6_000_000L), police.singleTransfers().stream().map(Transfer::amount).toList());
    }

    private Relief relief(String narrative, Transfer item) {
        return new Relief("홍길순", "", "", "", "", "우리은행", "111-222-333", "", "", "", "", narrative, List.of(item));
    }
}
