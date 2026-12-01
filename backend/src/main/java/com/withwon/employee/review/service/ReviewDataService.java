package com.withwon.employee.review.service;

import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.employee.review.controller.ReviewDataResponse;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Classified;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검수 화면 자료 조회(명세 EMP-11)의 서류 구역. 담당자 확인 뒤 사건의 서류 파일마다 최신 버전과, 그 버전의 가장 최근 AI 분류 제안(직원-5)을 준다.
 * 거래 구역(TRANSACTION)은 아직 없어 400이다.
 */
@Service
public class ReviewDataService {

    public static final String SECTION_EVIDENCE = "EVIDENCE";

    private final EmployeeIncidentAccessService access;
    private final AiEvidenceRepository evidences;
    private final AnalysisQueryService queries;

    public ReviewDataService(EmployeeIncidentAccessService access, AiEvidenceRepository evidences, AnalysisQueryService queries) {
        this.access = access;
        this.evidences = evidences;
        this.queries = queries;
    }

    @Transactional(readOnly = true)
    public ReviewDataResponse get(Long employeeId, Long incidentId, String section) {
        access.getAssignedIncident(employeeId, incidentId);
        if (!SECTION_EVIDENCE.equals(section)) {
            throw new ReviewRequestInvalidException("지원하지 않는 section입니다: " + section + " (가능한 값: " + SECTION_EVIDENCE + ")");
        }
        List<EvidenceVersion> latest = evidences.findLatestVersions(incidentId);
        Map<Long, Classified> classified = queries.classifications(incidentId);
        return new ReviewDataResponse(
                latest.stream().map(v -> new ReviewDataResponse.EvidenceFileItem(v.getEvidenceFile().getId(),
                        v.getEvidenceFile().getDocumentType(), v.getEvidenceFile().getClassificationSource(), v.getId())).toList(),
                latest.stream().filter(v -> classified.containsKey(v.getId())).map(v -> {
                    Classified c = classified.get(v.getId());
                    return new ReviewDataResponse.Classification(v.getEvidenceFile().getId(), v.getId(), c.version().getId(),
                            c.suggestion().documentType(), c.suggestion().reason(), c.suggestion().status(),
                            c.suggestion().evidence(), EvidenceFile.CLASSIFICATION_SOURCE_EMPLOYEE
                                    .equals(v.getEvidenceFile().getClassificationSource()));
                }).toList());
    }
}
