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
import com.withwon.integration.ai.dto.DocumentCheck;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Classified;
import com.withwon.integration.ai.service.AnalysisQueryService.DocChecked;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
        EvidenceVersion open = latestVersion(5, 11, "EVIDENCE", "CUSTOMER");
        EvidenceVersion decided = latestVersion(6, 12, "INCIDENT_CONFIRMATION", "EMPLOYEE");
        EvidenceVersion noSuggestion = latestVersion(7, 13, "RELIEF_APPLICATION", "CUSTOMER");
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(open, decided, noSuggestion));
        String evidence = "[{\"evidenceVersionId\":11,\"seq\":1,\"quote\":\"사건사고사실확인원\",\"verified\":true}]";
        when(queries.classifications(INCIDENT)).thenReturn(Map.of(
                11L, new Classified(version(21, 31, "PENDING"), new ClassifySuggestion("INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", evidence)),
                12L, new Classified(version(22, 32, "PENDING"), new ClassifySuggestion("INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", "[]")),
                99L, new Classified(version(23, 33, "PENDING"), new ClassifySuggestion("ID_CARD", "최신 버전이 아닌 서류", "VERIFIED", "[]"))));

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.evidenceFiles()).containsExactly(
                new ReviewDataResponse.EvidenceFileItem(5, "EVIDENCE", "CUSTOMER", 11),
                new ReviewDataResponse.EvidenceFileItem(6, "INCIDENT_CONFIRMATION", "EMPLOYEE", 12),
                new ReviewDataResponse.EvidenceFileItem(7, "RELIEF_APPLICATION", "CUSTOMER", 13));
        assertThat(response.classifications()).containsExactly(
                new ReviewDataResponse.Classification(5, 11, 21, "INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", evidence, false),
                new ReviewDataResponse.Classification(6, 12, 22, "INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", "[]", true));
    }

    private static final String ISSUE_EVIDENCE = "[{\"evidenceVersionId\":10,\"seq\":3,\"quote\":\"빈 칸\",\"verified\":true}]";

    /** 서류 파일 5는 버전 10(옛것)과 11(최신), 파일 6은 버전 12(최신)가 있다. */
    private void givenTwoFilesWithOldVersion() {
        EvidenceVersion old = latestVersion(5, 10, "EVIDENCE", "CUSTOMER");
        EvidenceVersion latest5 = latestVersion(5, 11, "EVIDENCE", "CUSTOMER");
        EvidenceVersion latest6 = latestVersion(6, 12, "INCIDENT_CONFIRMATION", "CUSTOMER");
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(latest5, latest6));
        when(evidences.findAllVersions(INCIDENT)).thenReturn(List.of(old, latest5, latest6));
    }

    private static DocChecked checked(boolean latestJob, DocumentCheck... documents) {
        return new DocChecked(version(40, 4, "PENDING"), List.of(documents), latestJob);
    }

    private static DocumentCheck check(long evidenceVersionId, boolean needsSupplement, String text) {
        return new DocumentCheck(evidenceVersionId, needsSupplement,
                text == null ? List.of() : List.of(new DocumentCheck.Issue(text, "VERIFIED", ISSUE_EVIDENCE)));
    }

    @Test
    void 서류_점검_결과는_서류_파일별로_보완_여부와_이유와_근거를_주고_점검한_버전이_최신이면_outdated가_아니다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.of(checked(true, check(11, true, "빈 칸이 있다"), check(12, false, null))));

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.documentChecks()).containsExactly(
                new ReviewDataResponse.DocumentCheckItem(5, 11, 40, true,
                        List.of(new ReviewDataResponse.DocumentIssue("빈 칸이 있다", "VERIFIED", ISSUE_EVIDENCE)), false),
                new ReviewDataResponse.DocumentCheckItem(6, 12, 40, false, List.of(), false));
    }

    @Test
    void 서류_점검_결과가_없는_사건은_빈_배열이고_오류가_없다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.empty());

        assertThat(service.get(7L, INCIDENT, "EVIDENCE").documentChecks()).isEmpty();
    }

    @Test
    void 서류가_새_버전으로_바뀌면_옛_버전_점검_결과는_빠지지_않고_outdated다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.of(checked(true, check(10, true, "빈 칸이 있다"), check(12, false, null))));

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.documentChecks()).extracting(ReviewDataResponse.DocumentCheckItem::evidenceFileId,
                ReviewDataResponse.DocumentCheckItem::evidenceVersionId, ReviewDataResponse.DocumentCheckItem::outdated)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(5L, 10L, true), org.assertj.core.groups.Tuple.tuple(6L, 12L, false));
    }

    @Test
    void 더_새_서류_점검_작업이_결과를_못_냈으면_이전_결과는_모두_outdated다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.of(checked(false, check(11, true, "빈 칸이 있다"), check(12, false, null))));

        assertThat(service.get(7L, INCIDENT, "EVIDENCE").documentChecks())
                .extracting(ReviewDataResponse.DocumentCheckItem::outdated).containsExactly(true, true);
    }

    @Test
    void 점검한_서류_버전이_사건의_서류에_없으면_예외를_던진다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.of(checked(true, check(99, false, null))));

        assertThatThrownBy(() -> service.get(7L, INCIDENT, "EVIDENCE")).isInstanceOf(IllegalStateException.class).hasMessageContaining("99");
    }

    @Test
    void 점검_뒤_새로_올린_서류_파일은_서류_점검_항목이_없다() {
        givenTwoFilesWithOldVersion();
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.of(checked(true, check(12, false, null))));

        assertThat(service.get(7L, INCIDENT, "EVIDENCE").documentChecks())
                .extracting(ReviewDataResponse.DocumentCheckItem::evidenceFileId).containsExactly(6L);
    }
}
