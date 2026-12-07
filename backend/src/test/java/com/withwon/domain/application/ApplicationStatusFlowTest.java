package com.withwon.domain.application;

import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewStateConflictException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ApplicationStatusFlowTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 12, 0);

    @Test
    void refundClosesOnlyAfterEmployeeConfirmsBranchPaymentReport() {
        Application refund = new Application(mock(Incident.class), "REFUND", "DRAFT");
        refund.submit(NOW, "key", "hash");
        refund.markAwaitingSupplement();
        refund.resumeAfterSupplement();
        refund.submitToFss();
        refund.receiveFssRefundDecision();
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        refund.notifyBranchPayment();
        assertEquals("REFUND_CONFIRMED", refund.getStatus());
        assertFalse(refund.isTerminal());
        refund.receiveBranchPayment();
        assertEquals("BRANCH_PAID", refund.getStatus());
        assertFalse(refund.isTerminal());
        refund.completeRefund(NOW);
        assertEquals("REFUNDED", refund.getStatus());
        assertTrue(refund.isTerminal());
    }

    @Test
    void refundExternalStepsCannotBeSkipped() {
        // 금감원 결정 전에는 영업점 통지나 지급 완료를 기록할 수 없다.
        Application submitted = new Application(mock(Incident.class), "REFUND", "FSS_SUBMITTED");
        assertThrows(ReviewStateConflictException.class, submitted::notifyBranchPayment);
        assertThrows(ReviewStateConflictException.class, submitted::receiveBranchPayment);
        assertThrows(ReviewStateConflictException.class, () -> submitted.completeRefund(NOW));

        Application decided = new Application(mock(Incident.class), "REFUND", "REFUND_CONFIRMED");
        assertThrows(ReviewStateConflictException.class, decided::receiveFssRefundDecision);
        assertThrows(ReviewStateConflictException.class, () -> decided.completeRefund(NOW));
    }

    @Test
    void compensationCannotCompleteBeforeApprovalAndPayoutQueue() {
        Application compensation = new Application(mock(Incident.class), "COMPENSATION", "REVIEW");
        assertThrows(ReviewStateConflictException.class, () -> compensation.completeCompensation(NOW));
        compensation.approveCompensation();
        assertFalse(compensation.isTerminal());
        compensation.awaitCompensationPayout();
        assertFalse(compensation.isTerminal());
        compensation.completeCompensation(NOW);
        assertEquals("COMPLETED", compensation.getStatus());
        assertTrue(compensation.isTerminal());
    }

    @Test
    void rejectionAndWithdrawalStopFurtherProcessing() {
        Application rejected = new Application(mock(Incident.class), "REFUND", "REVIEW");
        rejected.reject(NOW);
        assertTrue(rejected.isTerminal());
        assertThrows(ReviewStateConflictException.class, rejected::submitToFss);

        Application withdrawn = new Application(mock(Incident.class), "COMPENSATION", "AWAITING_SUPPLEMENT");
        withdrawn.withdraw();
        assertTrue(withdrawn.isTerminal());
        assertThrows(ReviewStateConflictException.class, withdrawn::approveCompensation);
    }
}
