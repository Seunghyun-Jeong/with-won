package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.version;
import static com.withwon.employee.review.service.ReviewTestFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.employee.review.controller.ReviewDataResponse;
import com.withwon.integration.ai.dto.ClassifySuggestion;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Classified;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// 검수 자료 조회(EMP-11)의 서류 구역. 담당자 확인, section 검사, 서류와 AI 분류 제안 묶기
class ReviewDataServiceTest {

    private static final long INCIDENT = 1L;

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final AiEvidenceRepository evidences = mock(AiEvidenceRepository.class);
    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final ReviewDataService service = new ReviewDataService(access, evidences, queries);

    private EvidenceVersion latestVersion(long fileId, long versionId, String documentType, String source) {
        EvidenceFile file = withId(new EvidenceFile(mock(Incident.class), documentType, true, true, "UPLOADED", source), fileId);
        return withId(new EvidenceVersion(file, 2, "key" + versionId, "n.pdf", "application/pdf", 1L, "sha", "UPLOADED", "DONE"), versionId);
    }

    @Test
    void 담당자가_아니면_거절하고_자료를_읽지_않는다() {
        when(access.getAssignedIncident(7L, INCIDENT)).thenThrow(new IncidentNotAssignedException());

        assertThatThrownBy(() -> service.get(7L, INCIDENT, "EVIDENCE")).isInstanceOf(IncidentNotAssignedException.class);
        verifyNoInteractions(evidences, queries);
    }

    @Test
    void TRANSACTION이나_모르는_section은_400이다() {
        for (String section : List.of("TRANSACTION", "evidence", "")) {
            assertThatThrownBy(() -> service.get(7L, INCIDENT, section)).isInstanceOf(ReviewRequestInvalidException.class);
        }
        verifyNoInteractions(evidences, queries);
    }

    @Test
    void 서류마다_최신_버전과_그_버전의_분류_제안을_주고_담당자가_확정한_서류는_decided다() {
        EvidenceVersion open = latestVersion(5, 11, "OTHER", "CUSTOMER");
        EvidenceVersion decided = latestVersion(6, 12, "POLICE_REPORT", "EMPLOYEE");
        EvidenceVersion noSuggestion = latestVersion(7, 13, "REFUND_FORM", "CUSTOMER");
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(open, decided, noSuggestion));
        String evidence = "[{\"evidenceVersionId\":11,\"seq\":1,\"quote\":\"사건사고사실확인원\",\"verified\":true}]";
        when(queries.classifications(INCIDENT)).thenReturn(Map.of(
                11L, new Classified(version(21, 31, "PENDING"), new ClassifySuggestion("POLICE_REPORT", "제목이 확인원이다", "VERIFIED", evidence)),
                12L, new Classified(version(22, 32, "PENDING"), new ClassifySuggestion("POLICE_REPORT", "제목이 확인원이다", "VERIFIED", "[]")),
                99L, new Classified(version(23, 33, "PENDING"), new ClassifySuggestion("ID_CARD", "최신 버전이 아닌 서류", "VERIFIED", "[]"))));

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.evidenceFiles()).containsExactly(
                new ReviewDataResponse.EvidenceFileItem(5, "OTHER", "CUSTOMER", 11),
                new ReviewDataResponse.EvidenceFileItem(6, "POLICE_REPORT", "EMPLOYEE", 12),
                new ReviewDataResponse.EvidenceFileItem(7, "REFUND_FORM", "CUSTOMER", 13));
        assertThat(response.classifications()).containsExactly(
                new ReviewDataResponse.Classification(5, 11, 21, "POLICE_REPORT", "제목이 확인원이다", "VERIFIED", evidence, false),
                new ReviewDataResponse.Classification(6, 12, 22, "POLICE_REPORT", "제목이 확인원이다", "VERIFIED", "[]", true));
    }
}
