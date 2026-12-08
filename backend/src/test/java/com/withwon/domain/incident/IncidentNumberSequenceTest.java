package com.withwon.domain.incident;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IncidentNumberSequenceTest {

    @Test
    void 잠금을_잡은_뒤_최댓값을_읽어_다음_번호를_만든다() {
        var repository = mock(IncidentRepository.class);
        when(repository.nextIncidentNumber()).thenCallRealMethod();
        when(repository.findMaxPcNumber()).thenReturn(26L);

        assertEquals("INC-PC27", repository.nextIncidentNumber());

        InOrder order = inOrder(repository);
        order.verify(repository).lockIncidentNumberSequence();
        order.verify(repository).findMaxPcNumber();
    }

    @Test
    void 사건번호가_하나도_없으면_1번부터_시작한다() {
        var repository = mock(IncidentRepository.class);
        when(repository.nextIncidentNumber()).thenCallRealMethod();
        when(repository.findMaxPcNumber()).thenReturn(null);

        assertEquals("INC-PC01", repository.nextIncidentNumber());
    }
}
