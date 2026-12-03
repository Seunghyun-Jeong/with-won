package com.withwon.employee.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.review.ApplicationReview;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.employee.report.controller.ReportSectionRequest;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 보고서 PDF 다운로드(EMP-35, 직원-41). 화면 제공이 먼저라 후순위이고, 지금 보이는 보고서 화면과 같은 권한 검사만 한다. */
@Service
public class ReportPdfService {

    private static final String REVIEW_TYPE_REPORT = "REPORT";

    private final ApplicationReviewRepository reviews;
    private final EmployeeIncidentAccessService access;
    private final ReportPdfRenderer renderer;
    private final ObjectMapper objectMapper;

    public ReportPdfService(ApplicationReviewRepository reviews, EmployeeIncidentAccessService access,
            ReportPdfRenderer renderer, ObjectMapper objectMapper) {
        this.reviews = reviews;
        this.access = access;
        this.renderer = renderer;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public byte[] render(Long employeeId, Long reportId) {
        ApplicationReview report = reviews.findById(reportId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("보고서를 찾을 수 없습니다: " + reportId));
        if (!REVIEW_TYPE_REPORT.equals(report.getReviewType())) {
            throw new ReviewTargetNotFoundException("보고서가 아닙니다: " + reportId);
        }
        access.getAssignedIncident(employeeId, report.getIncidentId());

        List<ReportSectionRequest> sections = readSections(report.getReviewData());
        return renderer.render(sections);
    }

    private List<ReportSectionRequest> readSections(String reviewData) {
        try {
            return objectMapper.readerForListOf(ReportSectionRequest.class).readValue(reviewData);
        } catch (Exception exception) {
            throw new IllegalStateException("Stored report sections are invalid.", exception);
        }
    }
}
