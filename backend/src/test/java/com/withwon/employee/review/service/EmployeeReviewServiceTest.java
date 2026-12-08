package com.withwon.employee.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.domain.review.ReviewType;
import com.withwon.employee.review.controller.AiChangePayload;
import com.withwon.employee.review.controller.ClassificationPayload;
import com.withwon.employee.review.controller.ReviewActionRequest;
import com.withwon.employee.review.controller.ReviewActionResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

// 담당자 확인, 사건 version 확인, 종류별 서비스 호출, version 올리기의 순서(EMP-09)
class EmployeeReviewServiceTest {

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final EntityManager em = mock(EntityManager.class);
    private final AiChangeReviewService aiChange = mock(AiChangeReviewService.class);
    private final TimelineReviewService timeline = mock(TimelineReviewService.class);
    private final ClassificationReviewService classification = mock(ClassificationReviewService.class);
    private final DiscrepancyReviewService discrepancy = mock(DiscrepancyReviewService.class);
    private final EmployeeReviewService service = new EmployeeReviewService(access, em, aiChange, timeline, classification, discrepancy);
    private final Incident incident = mock(Incident.class);
    private final ReviewActionRequest classify = new ReviewActionRequest(ReviewType.CLASSIFICATION, "UPDATE",
            new ClassificationPayload(5L, "ID_CARD"), "사유", 3L);

    @BeforeEach
    void assigned() {
        when(access.getAssignedIncident(7L, 1L)).thenReturn(incident);
        when(incident.getVersion()).thenReturn(3L);
    }

    @Test
    void 담당자가_아니면_403이고_아무것도_저장하지_않는다() {
        when(access.getAssignedIncident(8L, 1L)).thenThrow(new IncidentNotAssignedException());

        assertThatThrownBy(() -> service.save(8L, 1L, classify)).isInstanceOf(IncidentNotAssignedException.class);
        verifyNoInteractions(aiChange, timeline, classification, discrepancy, em);
    }

    @Test
    void 사건이_없으면_404다() {
        when(access.getAssignedIncident(7L, 99L)).thenThrow(new IncidentNotFoundException());

        assertThatThrownBy(() -> service.save(7L, 99L, classify)).isInstanceOf(IncidentNotFoundException.class);
    }

    @Test
    void 요청_version이_사건_version과_다르면_409이고_아무것도_저장하지_않는다() {
        var stale = new ReviewActionRequest(ReviewType.CLASSIFICATION, "UPDATE", new ClassificationPayload(5L, "ID_CARD"), "사유", 2L);

        assertThatThrownBy(() -> service.save(7L, 1L, stale)).isInstanceOf(IncidentVersionConflictException.class);
        verifyNoInteractions(aiChange, timeline, classification, discrepancy);
        verify(em, never()).lock(any(), any());
    }

    @Test
    void 종류별_서비스를_부르고_사건_version을_올린_뒤_올라간_값을_응답한다() {
        when(classification.review(anyLong(), anyLong(), anyString(), any(), anyString())).thenReturn(new ReviewResult("5", "CONFIRMED"));
        when(incident.getVersion()).thenReturn(3L, 4L);

        ReviewActionResponse response = service.save(7L, 1L, classify);

        assertThat(response).isEqualTo(new ReviewActionResponse(ReviewType.CLASSIFICATION, "5", "CONFIRMED", 4L));
        InOrder order = inOrder(classification, em);
        order.verify(em).refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        order.verify(classification).review(7L, 1L, "UPDATE", (ClassificationPayload) classify.payload(), "사유");
        order.verify(em).lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        verifyNoInteractions(aiChange, timeline, discrepancy);
    }

    @Test
    void 종류별_서비스가_실패하면_version을_올리지_않는다() {
        when(aiChange.review(anyLong(), anyLong(), anyString(), any(), any())).thenThrow(new IllegalStateException("실패"));
        var request = new ReviewActionRequest(ReviewType.AI_CHANGE, "APPROVE", new AiChangePayload(2L), null, 3L);

        assertThatThrownBy(() -> service.save(7L, 1L, request)).isInstanceOf(IllegalStateException.class);
        verify(em, never()).lock(any(), any());
    }
}
