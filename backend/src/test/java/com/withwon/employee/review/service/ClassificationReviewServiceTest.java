package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.review.controller.ClassificationPayload;
import com.withwon.employee.review.service.ReviewTestFixtures.InMemoryReviews;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClassificationReviewServiceTest {

    private static final long INCIDENT = 1L;

    private final EvidenceFileRepository files = mock(EvidenceFileRepository.class);
    private final InMemoryReviews reviews = new InMemoryReviews();
    private final ClassificationReviewService service = new ClassificationReviewService(files, reviews.history);
    private EvidenceFile file;

    @BeforeEach
    void ownFile() {
        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(INCIDENT);
        file = withId(new EvidenceFile(incident, "EVIDENCE", true, true, "UPLOADED", "CUSTOMER"), 5);
        when(files.findById(5L)).thenReturn(Optional.of(file));
    }

    @Test
    void 종류를_고치면_파일과_분류_출처가_바뀌고_이전_종류가_이력에_남는다() {
        ReviewResult result = service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "INCIDENT_CONFIRMATION"), "사건사고사실확인원임");

        assertThat(result).isEqualTo(new ReviewResult("5", "CONFIRMED"));
        assertThat(file.getDocumentType()).isEqualTo("INCIDENT_CONFIRMATION");
        assertThat(file.getClassificationSource()).isEqualTo("EMPLOYEE");
        ApplicationReview row = reviews.rows.get(0);
        assertThat(row.getReviewType()).isEqualTo("CLASSIFICATION");
        assertThat(row.getStatus()).isEqualTo("CONFIRMED");
        assertThat(row.getEmployeeId()).isEqualTo(7L);
        assertThat(row.getNote()).isEqualTo("사건사고사실확인원임");
        assertThat(row.getConfirmedAt()).isNotNull();
        assertThat(row.getVersionNo()).isEqualTo(1);
        assertThat(row.getPreviousReviewId()).isNull();
        assertThat(row.getReviewData()).contains("\"targetId\":\"5\"").contains("\"beforeDocumentType\":\"EVIDENCE\"")
                .contains("\"beforeClassificationSource\":\"CUSTOMER\"").contains("\"documentType\":\"INCIDENT_CONFIRMATION\"");
    }

    @Test
    void 같은_서류를_다시_고치면_앞_행을_가리키고_번호가_하나_늘어난다() {
        service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "INCIDENT_CONFIRMATION"), "첫 수정");
        service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "ID_CARD"), "다시 수정");

        ApplicationReview second = reviews.rows.get(1);
        assertThat(second.getPreviousReviewId()).isEqualTo(1L);
        assertThat(second.getVersionNo()).isEqualTo(2);
        assertThat(second.getReviewData()).contains("\"beforeDocumentType\":\"INCIDENT_CONFIRMATION\"")
                .contains("\"beforeClassificationSource\":\"EMPLOYEE\"");
    }

    @Test
    void 이_사건의_서류가_아니면_404다() {
        Incident other = mock(Incident.class);
        when(other.getId()).thenReturn(2L);
        when(files.findById(6L)).thenReturn(Optional.of(withId(new EvidenceFile(other, "EVIDENCE", true, true, "UPLOADED", "CUSTOMER"), 6)));

        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(6L, "ID_CARD"), "사유"))
                .isInstanceOf(ReviewTargetNotFoundException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(99L, "ID_CARD"), "사유"))
                .isInstanceOf(ReviewTargetNotFoundException.class);
    }

    @Test
    void 목록_밖_종류와_지금과_같은_종류와_빈_사유는_400이고_아무것도_바뀌지_않는다() {
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "PROXY_LETTER"), "사유"))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "EVIDENCE"), "사유"))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "UPDATE", new ClassificationPayload(5L, "ID_CARD"), " "))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.review(7, INCIDENT, "DELETE", new ClassificationPayload(5L, "ID_CARD"), "사유"))
                .isInstanceOf(ReviewRequestInvalidException.class);
        assertThat(file.getDocumentType()).isEqualTo("EVIDENCE");
        assertThat(reviews.rows).isEmpty();
    }
}
