package com.withwon.customer.evidence.service;

import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.CustomerConfirmation.Field;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfirmedApplicationValuesTest {
    private static CustomerConfirmation confirmation(String... keyValues) {
        var fields = new ArrayList<Field>();
        for (int i = 0; i < keyValues.length; i += 2) fields.add(new Field(keyValues[i], keyValues[i], keyValues[i + 1], false));
        return new CustomerConfirmation(LocalDateTime.of(2026, 12, 8, 10, 0), fields);
    }

    private static Relief relief(List<Transfer> transfers) {
        return new Relief("홍길순", "", "", "", "", "우리은행", "1002-273-508491", "", "", "", "", "경위", transfers);
    }

    private static Police police(String agency, String number, List<Transfer> single) {
        return new Police(agency, "2026-12-05", number, "경위", "1002-273-508491", single);
    }

    @Test
    void 확인한_값이_정규식_값보다_먼저_쓰인다() {
        var regex = relief(List.of(new Transfer("", "농협은행", "302-1187-4429-60", "", 1)));
        var confirmed = confirmation("name", "임재욱", "victimBank", "우리은행", "victimAccount", "1002-273-508491",
                "transfer1Bank", "농협은행", "transfer1Account", "302-1187-4429-61", "transfer1Amount", "6000000",
                "transfer1At", "2026-12-04 15:45");

        var result = ConfirmedApplicationValues.relief(regex, List.of(), List.of(confirmed));

        assertEquals("임재욱", result.name());
        assertEquals(List.of(new Transfer("2026-12-04T15:45", "농협은행", "302-1187-4429-61", "", 6_000_000L)), result.transfers());

        var policeResult = ConfirmedApplicationValues.police(police("엉뚱경찰서", "2026-1", List.of()),
                List.of(confirmation("caseNumber", "2026-072604", "issuer", "대전유성누리경찰서장")));
        assertEquals("2026-072604", policeResult.reportNumber());
        assertEquals("대전유성누리경찰서", policeResult.agency());
    }

    @Test
    void 확인한_값이_없으면_정규식_값을_쓴다() {
        var regex = relief(List.of(new Transfer("", "농협은행", "302-1187-4429-61", "엄태식", 6_000_000L)));
        assertEquals(regex, ConfirmedApplicationValues.relief(regex, List.of(), List.of()));
        var extracted = police("대전유성누리경찰서", "2026-072604", List.of());
        assertEquals(extracted, ConfirmedApplicationValues.police(extracted, List.of()));

        // 확인 서류가 있어도 비어 있는 칸은 정규식 값을 남긴다.
        var partial = confirmation("name", "", "transfer1Amount", "");
        assertEquals(regex, ConfirmedApplicationValues.relief(regex, List.of(), List.of(partial)));
        assertEquals(extracted, ConfirmedApplicationValues.police(extracted, List.of(confirmation("caseNumber", " ", "issuer", ""))));
    }

    @Test
    void 확인한_이체에_같은_계좌의_정규식_예금주가_붙는다() {
        var regex = relief(List.of());
        var policeTransfers = List.of(new Transfer("", "농협은행", "302-1187-4429-61", "엄태식", 6_000_000L));
        var confirmed = confirmation("transfer1Bank", "농협은행", "transfer1Account", "3021187442961", "transfer1Amount", "6000000",
                "transfer2Bank", "기업은행", "transfer2Account", "010-447281-01-019", "transfer2Amount", "8500000");

        var result = ConfirmedApplicationValues.relief(regex, policeTransfers, List.of(confirmed));

        assertEquals(List.of("엄태식", ""), result.transfers().stream().map(Transfer::holder).toList());
        assertEquals(List.of(6_000_000L, 8_500_000L), result.transfers().stream().map(Transfer::amount).toList());
    }
}
