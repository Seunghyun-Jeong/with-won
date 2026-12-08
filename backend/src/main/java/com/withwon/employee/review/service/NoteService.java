package com.withwon.employee.review.service;

import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ApplicationReviewRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 직원-21: 담당 직원만 사건에 메모를 남긴다. 승인/반려 흐름이 없는 기록이라 status는 고정값이다.
@Service
public class NoteService {

    private static final String REVIEW_TYPE_NOTE = "NOTE";
    private static final String STATUS_RECORDED = "RECORDED";

    private final EmployeeIncidentAccessService access;
    private final ApplicationReviewRepository reviews;
    private final EntityManager em;

    public NoteService(EmployeeIncidentAccessService access, ApplicationReviewRepository reviews, EntityManager em) {
        this.access = access;
        this.reviews = reviews;
        this.em = em;
    }

    @Transactional
    public ApplicationReview create(Long employeeId, Long incidentId, String content) {
        access.getAssignedIncident(employeeId, incidentId);

        ApplicationReview review = reviews.save(new ApplicationReview(
                incidentId, employeeId, REVIEW_TYPE_NOTE, STATUS_RECORDED,
                null, content, null, null, 1));
        // created_at은 DB 기본값(CURRENT_TIMESTAMP)이라 insert 직후 엔티티에는 비어 있다.
        em.flush();
        em.refresh(review);
        return review;
    }
}
