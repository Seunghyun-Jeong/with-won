package com.withwon.integration.ai.service;

import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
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
}
