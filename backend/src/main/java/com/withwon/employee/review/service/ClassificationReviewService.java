package com.withwon.employee.review.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.review.ReviewType;
import com.withwon.employee.review.controller.ClassificationPayload;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 담당자가 서류 종류를 고친다(직원-5 담당자 수정, EMP-09 CLASSIFICATION). AI 자동 분류(ClassifyService)는 제안만 ai_analysis_versions에 저장하고 document_type은 바꾸지 않는다. 이 서비스가 담당자의 확정을 받아 바꾼다.
 * 고객과 담당자 값은 사람의 결정이고 AI만 기계 값이라, 나중에 필수 서류 체크리스트가 document_type을 읽을 때 AI 오분류가 '갖춤'으로 통과하지 않는다(정리는 AI, 결정은 사람).
 * evidence_files.document_type과 classification_source를 바꾸고, 바꾸기 전 값과 사유를 application_reviews 행으로 남긴다.
 */
@Service
public class ClassificationReviewService {

    private static final String STATUS_CONFIRMED = "CONFIRMED";

    public enum Action {
        UPDATE
    }

    private final EvidenceFileRepository files;
    private final ReviewHistory history;

    public ClassificationReviewService(EvidenceFileRepository files, ReviewHistory history) {
        this.files = files;
        this.history = history;
    }

    public ReviewResult review(long employeeId, long incidentId, String action, ClassificationPayload payload, String reason) {
        ReviewInput.action(Action.class, action);
        ReviewInput.requireReason(reason);
        EvidenceFile file = files.findById(payload.evidenceFileId())
                .filter(f -> f.getIncident().getId().equals(incidentId))
                .orElseThrow(() -> new ReviewTargetNotFoundException("이 사건의 서류 파일이 아닙니다: " + payload.evidenceFileId()));
        DocumentType type = DocumentType.find(payload.documentType())
                .orElseThrow(() -> new ReviewRequestInvalidException("서류 종류 목록에 없는 값입니다: " + payload.documentType()));
        if (type.name().equals(file.getDocumentType())) {
            throw new ReviewRequestInvalidException("지금 서류 종류와 같습니다: " + type);
        }

        String targetId = String.valueOf(file.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("beforeDocumentType", file.getDocumentType());
        data.put("beforeClassificationSource", file.getClassificationSource());
        data.put("documentType", type.name());
        String reviewType = ReviewType.CLASSIFICATION.name();
        history.record(incidentId, employeeId, reviewType, STATUS_CONFIRMED, reason, targetId, data,
                history.latest(incidentId, reviewType, targetId));
        file.reclassifyByEmployee(type.name());
        return new ReviewResult(targetId, STATUS_CONFIRMED);
    }
}
