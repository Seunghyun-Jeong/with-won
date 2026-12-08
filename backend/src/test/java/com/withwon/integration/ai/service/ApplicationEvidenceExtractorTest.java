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

    @Test
    void readsReportDateFromTheLineAfterTheLabelAndKeepsTheNarrativeClean() {
        var police = ApplicationEvidenceExtractor.police(FormLines.police(
                "사건사고사실확인원", "피해상황", "금 14,500,000원 (6,000,000원, 8,500,000원 2회 이체) 피해",
                "사고개요", "(신고내용)",
                "성명불상 피의자가 정부지원 대환대출을 해 주겠다며 기존 대출 상환 명목으로 피해자에게 피해자 명의 우리",
                "은행 계좌(1002-273-508491)에서 농협은행 302-1187-4429-61(예금주 엄태식)로 6,000,000원, 기업은",
                "행 010-447281-01-019(예금주 탁민혜)로 8,500,000원을 각 이체하게 하여 편취하였다는 신고임.",
                "접수(신고)일시", "2026. 12. 5. 11:20", "용도", "금융회사 제출용",
                "※ 사건 접수번호 대전유성누리경찰서 2026-072604 (2026.12.05)", "2026년 12월 9일", "대전유성누리경찰서장"));

        assertEquals("2026-12-05", police.reportDate());
        assertEquals("대전유성누리경찰서", police.agency());
        assertEquals("2026-072604", police.reportNumber());
        assertTrue(police.narrative().startsWith("성명불상 피의자가"), police.narrative());
        assertTrue(police.narrative().endsWith("신고임."), police.narrative());
    }

    private Relief relief(String narrative, Transfer item) {
        return new Relief("홍길순", "", "", "", "", "우리은행", "111-222-333", "", "", "", "", narrative, List.of(item));
    }
}
