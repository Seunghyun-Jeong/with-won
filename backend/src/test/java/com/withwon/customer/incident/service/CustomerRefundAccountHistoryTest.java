package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomerRefundAccountHistoryTest {
    private final ApplicationFormVersionRepository versions = mock(ApplicationFormVersionRepository.class);
    private final CustomerRefundAccountHistory history = new CustomerRefundAccountHistory(versions, new ObjectMapper());

    @Test
    void listsNewestVersionPerAccountAndMasksTheNumber() {
        var recent = version(20L, "012-345-6789", "Customer");
        var duplicate = version(19L, "0123456789", "Customer");
        var incomplete = version(18L, "9876543210", "");
        when(versions.findRecentCustomerSubmissions(7L, PageRequest.of(0, 50)))
                .thenReturn(List.of(recent, duplicate, incomplete));

        assertEquals(List.of(new CustomerRefundAccountHistory.HistoryEntry(20L, "Example Bank", "****6789")),
                history.recent(7L));
    }

    @Test
    void resolvesFullAccountOnlyThroughTheCustomerScopedSubmissionLookup() {
        var submitted = version(20L, "012-345-6789", "Customer");
        when(versions.findCustomerSubmission(7L, 20L)).thenReturn(Optional.of(submitted));
        when(versions.findCustomerSubmission(8L, 20L)).thenReturn(Optional.empty());

        assertEquals("012-345-6789", history.resolve(7L, 20L).accountInfo());
        assertThrows(IllegalArgumentException.class, () -> history.resolve(8L, 20L));
    }

    private ApplicationFormVersion version(long id, String number, String holder) {
        var version = mock(ApplicationFormVersion.class);
        when(version.getId()).thenReturn(id);
        when(version.getFormData()).thenReturn("""
                {"refundAssetAccount":{"financialInstitution":"Example Bank","accountInfo":"%s","holderName":"%s"}}
                """.formatted(number, holder));
        return version;
    }
}
