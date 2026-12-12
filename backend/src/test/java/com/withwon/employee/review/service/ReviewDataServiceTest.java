package com.withwon.employee.review.service;

import static com.withwon.employee.review.service.ReviewTestFixtures.version;
import static com.withwon.employee.review.service.ReviewTestFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.domain.transaction.TransactionReviewProjection;
import com.withwon.domain.customer.Customer;
import com.withwon.employee.review.controller.ReviewDataResponse;
import com.withwon.integration.ai.dto.ClassifySuggestion;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.DocumentCheck;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Classified;
import com.withwon.integration.ai.service.AnalysisQueryService.DocChecked;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

// 검수 자료 조회(EMP-11)의 서류 구역. 담당자 확인, section 검사, 서류와 AI 분류 제안 묶기
class ReviewDataServiceTest {

    private static final long INCIDENT = 1L;

    private final EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
    private final AiEvidenceRepository evidences = mock(AiEvidenceRepository.class);
    private final AnalysisQueryService queries = mock(AnalysisQueryService.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final ReviewDataService service = new ReviewDataService(access, evidences, queries, transactions,
            new UploadPrecheckQueryService(null, null, evidences, jobs, transactions, null));

    private EvidenceVersion latestVersion(long fileId, long versionId, String documentType, String source) {
        EvidenceFile file = withId(new EvidenceFile(mock(Incident.class), documentType, true, true, "UPLOADED", source), fileId);
        return withId(new EvidenceVersion(file, 2, "key" + versionId, "n.pdf", "application/pdf", 1L, "sha", "UPLOADED", "DONE"), versionId);
    }

    @Test
    void 담당자가_아니면_거절하고_자료를_읽지_않는다() {
        when(access.getViewableIncident(7L, INCIDENT)).thenThrow(new IncidentNotAssignedException());

        assertThatThrownBy(() -> service.get(7L, INCIDENT, "EVIDENCE")).isInstanceOf(IncidentNotAssignedException.class);
        verifyNoInteractions(evidences, queries, transactions);
    }

    @Test
    void 모르는_section은_400이다() {
        for (String section : List.of("evidence", "", "transaction")) {
            assertThatThrownBy(() -> service.get(7L, INCIDENT, section)).isInstanceOf(ReviewRequestInvalidException.class);
        }
        verifyNoInteractions(evidences, queries, transactions);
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
                new ReviewDataResponse.EvidenceFileItem(5, "EVIDENCE", "CUSTOMER", 11, "n.pdf", "application/pdf", null),
                new ReviewDataResponse.EvidenceFileItem(6, "INCIDENT_CONFIRMATION", "EMPLOYEE", 12, "n.pdf", "application/pdf", null),
                new ReviewDataResponse.EvidenceFileItem(7, "RELIEF_APPLICATION", "CUSTOMER", 13, "n.pdf", "application/pdf", null));
        assertThat(response.evidenceFiles()).extracting(ReviewDataResponse.EvidenceFileItem::fileName,
                ReviewDataResponse.EvidenceFileItem::mimeType).containsOnly(org.assertj.core.groups.Tuple.tuple("n.pdf", "application/pdf"));
        assertThat(response.classifications()).containsExactly(
                new ReviewDataResponse.Classification(5, 11, 21, "INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", evidence, false),
                new ReviewDataResponse.Classification(6, 12, 22, "INCIDENT_CONFIRMATION", "제목이 확인원이다", "VERIFIED", "[]", true));
    }

    @Test
    void 고객이_확인한_서류는_확인_내용에_서류_원본에서_읽은_값을_붙여_주고_확인하지_않은_서류는_null이다() {
        EvidenceVersion idCard = latestVersion(8, 14, "ID_CARD", "CUSTOMER");
        idCard.completeExtraction("{\"kind\":\"LINE\",\"reader\":\"PDF_TEXT\",\"fragments\":["
                + "{\"seq\":1,\"page\":1,\"bbox\":{\"x\":0.17,\"y\":0.34,\"w\":0.1,\"h\":0.05},\"text\":\"김우리\"},"
                + "{\"seq\":2,\"page\":1,\"bbox\":{\"x\":0.17,\"y\":0.41,\"w\":0.24,\"h\":0.05},\"text\":\"900512-2123456\"}]}", "{}");
        LocalDateTime confirmedAt = LocalDateTime.of(2026, 12, 7, 10, 0);
        idCard.confirmByCustomer(new CustomerConfirmation(confirmedAt, List.of(
                new CustomerConfirmation.Field("name", "성명", "김우리", false),
                new CustomerConfirmation.Field("birthDate", "생년월일", "1990-05-13", true),
                new CustomerConfirmation.Field("issueDate", "발급일", "2015-03-02", true))).toJson());
        EvidenceVersion unconfirmed = latestVersion(9, 15, "RELIEF_APPLICATION", "CUSTOMER");
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(idCard, unconfirmed));
        when(queries.classifications(INCIDENT)).thenReturn(Map.of());

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.evidenceFiles().get(1).customerConfirmation()).isNull();
        var confirmation = response.evidenceFiles().get(0).customerConfirmation();
        assertThat(confirmation.confirmedAt()).isEqualTo(confirmedAt);
        assertThat(confirmation.fields()).containsExactly(
                new ReviewDataResponse.ConfirmedField("name", "성명", "김우리", false, "김우리"),
                new ReviewDataResponse.ConfirmedField("birthDate", "생년월일", "1990-05-13", true, "1990-05-12"),
                new ReviewDataResponse.ConfirmedField("issueDate", "발급일", "2015-03-02", true, null));
    }

    @Test
    void 확인_내용의_서류_원본_값은_PRECHECK_결과의_LLM_이체_칸도_포함한다() {
        EvidenceVersion police = latestVersion(8, 14, "INCIDENT_CONFIRMATION", "CUSTOMER");
        police.completeExtraction("{\"kind\":\"LINE\",\"reader\":\"PDF_TEXT\",\"fragments\":[{\"seq\":1,\"page\":1,"
                + "\"bbox\":{\"x\":0.1,\"y\":0.3,\"w\":0.8,\"h\":0.02},\"text\":\"(신고내용) 피해자 명의 우리은행 계좌(1002-829-146375)에서 "
                + "국민은행 941802-00-275816(예금주 변상철)로 6,700,000원, 하나은행 620-308815-27507(예금주 주예린)로 5,000,000원을 이체하게 하여 편취하였다는 신고임.\"}]}", "{}");
        police.confirmByCustomer(new CustomerConfirmation(LocalDateTime.of(2026, 12, 7, 10, 0), List.of(
                new CustomerConfirmation.Field("transfer3Amount", "이체 3 금액", "3000000", false))).toJson());
        AiJob precheck = new AiJob(INCIDENT, JobType.PRECHECK, "fp", "key", "{}", "h");
        precheck.complete(MaskingStatus.DONE, null,
                JsonMapper.shared().writeValueAsString(new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.of(),
                        List.of(new FoundTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L, 1)))), LocalDateTime.now());
        when(jobs.findByRequestKey(any())).thenReturn(Optional.of(precheck));
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(police));
        when(queries.classifications(INCIDENT)).thenReturn(Map.of());

        var confirmation = service.get(7L, INCIDENT, "EVIDENCE").evidenceFiles().getFirst().customerConfirmation();

        assertThat(confirmation.fields()).containsExactly(
                new ReviewDataResponse.ConfirmedField("transfer3Amount", "이체 3 금액", "3000000", false, "3000000"));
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

    private static final long CUSTOMER = 3L;
    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 20, 10, 30);

    private void givenIncidentOfCustomer() {
        Incident incident = mock(Incident.class);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(CUSTOMER);
        when(incident.getCustomer()).thenReturn(customer);
        when(access.getViewableIncident(7L, INCIDENT)).thenReturn(incident);
    }

    private static TransactionReviewProjection candidate(long id, String amount, String reviewStatus, int reservedByOther) {
        TransactionReviewProjection row = mock(TransactionReviewProjection.class);
        when(row.getTransactionId()).thenReturn(id);
        when(row.getAmount()).thenReturn(new BigDecimal(amount));
        when(row.getOccurredAt()).thenReturn(AT);
        when(row.getCounterpartyBank()).thenReturn("국민");
        when(row.getCounterpartyAccount()).thenReturn("123-456-789");
        when(row.getReviewStatus()).thenReturn(reviewStatus);
        when(row.getReservedByOtherIncident()).thenReturn(reservedByOther);
        return row;
    }

    private static OutgoingTransactionProjection confirmedRow(long id, String amount) {
        OutgoingTransactionProjection row = mock(OutgoingTransactionProjection.class);
        when(row.getTransactionId()).thenReturn(id);
        when(row.getAmount()).thenReturn(new BigDecimal(amount));
        when(row.getOccurredAt()).thenReturn(AT);
        when(row.getCounterpartyBank()).thenReturn("국민");
        when(row.getCounterpartyAccount()).thenReturn("123-456-789");
        return row;
    }

    @Test
    void 거래_구역은_사건_고객의_출금_거래와_확정_거래와_확정_금액을_주고_서류_구역은_비운다() {
        givenIncidentOfCustomer();
        List<TransactionReviewProjection> candidates = List.of(
                candidate(1, "1000000.00", "PENDING", 0), candidate(2, "250000.00", "CONFIRMED", 0),
                candidate(3, "30000.00", "REJECTED", 0), candidate(4, "50000.00", null, 1), candidate(5, "70000.00", null, 0));
        List<OutgoingTransactionProjection> confirmed = List.of(confirmedRow(2, "250000.00"), confirmedRow(6, "1000.50"));
        when(transactions.findReviewCandidates(CUSTOMER, INCIDENT)).thenReturn(candidates);
        when(transactions.findConfirmed(INCIDENT)).thenReturn(confirmed);

        ReviewDataResponse response = service.get(7L, INCIDENT, "TRANSACTION");

        assertThat(response.availableTransactions()).extracting(ReviewDataResponse.AvailableTransaction::transactionId,
                ReviewDataResponse.AvailableTransaction::reviewStatus, ReviewDataResponse.AvailableTransaction::reservedByOtherIncident)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1L, "PENDING", false), org.assertj.core.groups.Tuple.tuple(2L, "CONFIRMED", false),
                        org.assertj.core.groups.Tuple.tuple(3L, "REJECTED", false), org.assertj.core.groups.Tuple.tuple(4L, null, true),
                        org.assertj.core.groups.Tuple.tuple(5L, null, false));
        assertThat(response.availableTransactions().get(0)).isEqualTo(new ReviewDataResponse.AvailableTransaction(
                1, new BigDecimal("1000000.00"), AT, "국민", "123-456-789", "PENDING", false));
        assertThat(response.confirmedTransactions()).extracting(c -> c.transactionId()).containsExactly(2L, 6L);
        assertThat(response.confirmedDamageAmount()).isEqualByComparingTo("251000.50");
        assertThat(response.evidenceFiles()).isEmpty();
        assertThat(response.classifications()).isEmpty();
        assertThat(response.documentChecks()).isEmpty();
        verifyNoInteractions(evidences, queries);
    }

    @Test
    void 확정_거래가_없으면_확정_금액은_0이다() {
        givenIncidentOfCustomer();
        when(transactions.findReviewCandidates(CUSTOMER, INCIDENT)).thenReturn(List.of());
        when(transactions.findConfirmed(INCIDENT)).thenReturn(List.of());

        ReviewDataResponse response = service.get(7L, INCIDENT, "TRANSACTION");

        assertThat(response.confirmedTransactions()).isEmpty();
        assertThat(response.confirmedDamageAmount()).isEqualByComparingTo("0");
    }

    @Test
    void 서류_구역은_거래_목록을_비우고_확정_금액은_null이다() {
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of());
        when(queries.classifications(INCIDENT)).thenReturn(Map.of());
        when(queries.docChecks(INCIDENT)).thenReturn(Optional.empty());

        ReviewDataResponse response = service.get(7L, INCIDENT, "EVIDENCE");

        assertThat(response.availableTransactions()).isEmpty();
        assertThat(response.confirmedTransactions()).isEmpty();
        assertThat(response.confirmedDamageAmount()).isNull();
        verifyNoInteractions(transactions);
    }
}
