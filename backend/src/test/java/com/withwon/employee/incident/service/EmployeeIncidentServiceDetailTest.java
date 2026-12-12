package com.withwon.employee.incident.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.assignment.StatusHistoryRepository;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.employee.Employee;
import com.withwon.domain.employee.EmployeeRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentViewGrant;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.review.ApplicationReviewRepository;
import com.withwon.domain.application.Application;
import com.withwon.domain.decision.Decision;
import com.withwon.domain.decision.DecisionRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.supplement.SupplementResponse;
import com.withwon.domain.supplement.SupplementResponseRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.incident.dto.EmployeeIncidentDetailResponse;
import com.withwon.integration.ai.service.AnalysisQueryService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EmployeeIncidentServiceDetailTest {

    private static final long INCIDENT_ID = 1L;
    private static final long ME = 9L;

    private TransactionRepository transactions;
    private SupplementRequestRepository supplementRequests;
    private SupplementResponseRepository supplementResponses;
    private EvidenceVersionRepository evidenceVersions;
    private DecisionRepository decisions;
    private ApplicationRepository applications;
    private StatusHistoryRepository histories;
    private Incident incident;
    private Employee assignee;
    private EmployeeIncidentAccessService incidentAccess;
    private EmployeeIncidentService service;

    @BeforeEach
    void setUp() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        incidentAccess = mock(EmployeeIncidentAccessService.class);
        transactions = mock(TransactionRepository.class);
        supplementRequests = mock(SupplementRequestRepository.class);
        supplementResponses = mock(SupplementResponseRepository.class);
        evidenceVersions = mock(EvidenceVersionRepository.class);
        decisions = mock(DecisionRepository.class);
        applications = mock(ApplicationRepository.class);
        histories = mock(StatusHistoryRepository.class);
        service = new EmployeeIncidentService(mock(EmployeeRepository.class), incidents,
                applications, supplementRequests,
                mock(AmendmentRequestRepository.class), mock(ApplicationFormVersionRepository.class),
                mock(ApplicationReviewRepository.class), mock(AiAnalysisVersionRepository.class),
                mock(RefundResultRecordRepository.class), mock(AuditLogRepository.class),
                transactions, mock(AnalysisQueryService.class),
                supplementResponses, evidenceVersions, decisions,
                histories,
                new com.fasterxml.jackson.databind.ObjectMapper(), incidentAccess);
        incident = mock(Incident.class);
        assignee = mock(Employee.class);
        when(incident.getAssignedEmployee()).thenReturn(assignee);
        when(incident.getCustomer()).thenReturn(mock(Customer.class));
        when(incidents.findById(INCIDENT_ID)).thenReturn(Optional.of(incident));
    }

    private static OutgoingTransactionProjection tx(String amount) {
        OutgoingTransactionProjection row = mock(OutgoingTransactionProjection.class);
        when(row.getAmount()).thenReturn(new BigDecimal(amount));
        return row;
    }

    private EmployeeIncidentDetailResponse detail() {
        return service.getDetail(INCIDENT_ID, ME, Set.of(), null, null, null);
    }

    @Test
    void 담당자는_모든_권한을_갖고_열람_종료일은_없다() {
        when(assignee.getId()).thenReturn(ME);

        var response = detail();

        assertThat(response.permissions().assignedToMe()).isTrue();
        assertThat(response.permissions().canView()).isTrue();
        assertThat(response.permissions().canEdit()).isTrue();
        assertThat(response.permissions().canApprove()).isTrue();
        assertThat(response.viewUntil()).isNull();
    }

    @Test
    void 열람_권한자는_읽기만_되고_열람_종료일을_받는다() {
        when(assignee.getId()).thenReturn(8L);
        var grant = mock(IncidentViewGrant.class);
        when(grant.getViewUntil()).thenReturn(java.time.LocalDate.of(2026, 12, 31));
        when(incidentAccess.findActiveGrant(ME, INCIDENT_ID)).thenReturn(Optional.of(grant));

        var response = detail();

        assertThat(response.permissions().assignedToMe()).isFalse();
        assertThat(response.permissions().canView()).isTrue();
        assertThat(response.permissions().canEdit()).isFalse();
        assertThat(response.permissions().canApprove()).isFalse();
        assertThat(response.viewUntil()).isEqualTo(java.time.LocalDate.of(2026, 12, 31));
        assertThat(response.customerProfile()).isNotNull();
    }

    @Test
    void 담당자도_열람_권한자도_아니면_모든_권한이_없고_내용을_비운다() {
        when(assignee.getId()).thenReturn(8L);
        when(incidentAccess.findActiveGrant(ME, INCIDENT_ID)).thenReturn(Optional.empty());

        var response = detail();

        assertThat(response.permissions().assignedToMe()).isFalse();
        assertThat(response.permissions().canView()).isFalse();
        assertThat(response.permissions().canEdit()).isFalse();
        assertThat(response.permissions().canApprove()).isFalse();
        assertThat(response.viewUntil()).isNull();
        assertThat(response.customerProfile()).isNull();
    }

    @Test
    void 담당자면_신청과_확정_피해액_합계와_건수를_채운다() {
        when(assignee.getId()).thenReturn(ME);
        var a = tx("1000000.50");
        var b = tx("234000");
        var c = tx("1000000.50");
        when(transactions.findSelectedOutgoing(INCIDENT_ID)).thenReturn(List.of(a, b, c));
        when(transactions.findConfirmed(INCIDENT_ID)).thenReturn(List.of(a));

        var summary = detail().damageSummary();

        assertThat(summary.claimedAmount()).isEqualByComparingTo("2234001.00");
        assertThat(summary.claimedCount()).isEqualTo(3);
        assertThat(summary.confirmedAmount()).isEqualByComparingTo("1000000.50");
        assertThat(summary.confirmedCount()).isEqualTo(1);
    }

    @Test
    void 거래가_없으면_0원_0건이다() {
        when(assignee.getId()).thenReturn(ME);
        when(transactions.findSelectedOutgoing(INCIDENT_ID)).thenReturn(List.of());
        when(transactions.findConfirmed(INCIDENT_ID)).thenReturn(List.of());

        var summary = detail().damageSummary();

        assertThat(summary.claimedAmount()).isEqualByComparingTo("0");
        assertThat(summary.claimedCount()).isZero();
        assertThat(summary.confirmedAmount()).isEqualByComparingTo("0");
        assertThat(summary.confirmedCount()).isZero();
    }

    @Test
    void 담당자에게_신고한_출금_계좌의_끝_네_자리만_보여준다() {
        when(assignee.getId()).thenReturn(ME);
        var first = tx("1000");
        var duplicate = tx("2000");
        var second = tx("3000");
        var tooShort = tx("4000");
        var missing = tx("5000");
        when(first.getCustomerAccountNumber()).thenReturn("111-222-1234");
        when(duplicate.getCustomerAccountNumber()).thenReturn("1112221234");
        when(second.getCustomerAccountNumber()).thenReturn("888-999-5678");
        when(tooShort.getCustomerAccountNumber()).thenReturn("4321");
        when(first.getCounterpartyAccount()).thenReturn("777-000-9999");
        when(transactions.findSelectedOutgoing(INCIDENT_ID)).thenReturn(List.of(first, duplicate, second, tooShort, missing));

        assertThat(detail().customerProfile().maskedDebitAccounts()).containsExactly("•••-•••-1234", "•••-•••-5678");
    }

    @Test
    void 담당자가_아니면_피해액은_null이고_거래를_조회하지_않는다() {
        when(assignee.getId()).thenReturn(ME + 1);

        var response = detail();
        assertThat(response.damageSummary()).isNull();
        assertThat(response.customerProfile()).isNull();

        verify(transactions, never()).findSelectedOutgoing(any());
        verify(transactions, never()).findConfirmed(any());
    }

    @Test
    void 영업점_통지_이력을_환급_상세에_표시한다() {
        when(assignee.getId()).thenReturn(ME);
        Application refund = mock(Application.class);
        when(refund.getId()).thenReturn(12L);
        when(refund.getApplicationType()).thenReturn("REFUND");
        when(refund.getStatus()).thenReturn("REFUND_CONFIRMED");
        when(applications.findAllByIncident_IdOrderByIdAsc(INCIDENT_ID)).thenReturn(List.of(refund));
        when(histories.existsByApplicationIdAndEventType(12L, "REFUND_BRANCH_NOTICE")).thenReturn(true);

        assertThat(detail().refundBranchNotified()).isTrue();
    }

    private SupplementRequest supplementRequest(long id, String requiredItems) {
        SupplementRequest request = mock(SupplementRequest.class);
        when(request.getId()).thenReturn(id);
        when(request.getStatus()).thenReturn("RESPONDED");
        when(request.getMessage()).thenReturn("통장 사본을 다시 올려 주세요.");
        when(request.getRequiredItems()).thenReturn(requiredItems);
        when(supplementRequests.findAllByIncident_IdOrderByCreatedAtDesc(INCIDENT_ID)).thenReturn(List.of(request));
        return request;
    }

    private EmployeeIncidentDetailResponse supplementDetail() {
        return service.getDetail(INCIDENT_ID, ME, Set.of("SUPPLEMENTS"), null, null, null);
    }

    @Test
    void SUPPLEMENTS는_안내문과_요청_자료와_고객_답변_파일을_준다() {
        when(assignee.getId()).thenReturn(ME);
        supplementRequest(5L, "[\"통장 사본\",\"신분증\"]");
        SupplementResponse reply = mock(SupplementResponse.class);
        when(reply.getId()).thenReturn(70L);
        when(reply.getSupplementRequestId()).thenReturn(5L);
        when(reply.getMessage()).thenReturn("다시 올렸습니다.");
        when(reply.getSubmittedAt()).thenReturn(LocalDateTime.of(2026, 12, 4, 10, 0));
        when(reply.getEvidenceVersionIds()).thenReturn("[300]");
        when(supplementResponses.findAllBySupplementRequest_IdInOrderBySubmittedAtAsc(List.of(5L)))
                .thenReturn(List.of(reply));
        EvidenceFile file = mock(EvidenceFile.class);
        when(file.getId()).thenReturn(40L);
        when(file.getDocumentType()).thenReturn("BANK_STATEMENT");
        EvidenceVersion version = mock(EvidenceVersion.class);
        when(version.getId()).thenReturn(300L);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getOriginalName()).thenReturn("통장.pdf");
        when(evidenceVersions.findAllById(List.of(300L))).thenReturn(List.of(version));

        var request = supplementDetail().supplementRequests().get(0);

        assertThat(request.message()).isEqualTo("통장 사본을 다시 올려 주세요.");
        assertThat(request.requestedItems()).containsExactly("통장 사본", "신분증");
        assertThat(request.responses()).hasSize(1);
        var response = request.responses().get(0);
        assertThat(response.message()).isEqualTo("다시 올렸습니다.");
        assertThat(response.evidenceFiles()).hasSize(1);
        assertThat(response.evidenceFiles().get(0).fileName()).isEqualTo("통장.pdf");
        assertThat(response.evidenceFiles().get(0).documentType()).isEqualTo("BANK_STATEMENT");
        assertThat(response.evidenceFiles().get(0).evidenceVersionId()).isEqualTo(300L);
        assertThat(response.evidenceFiles().get(0).evidenceFileId()).isEqualTo(40L);
    }

    @Test
    void 답변이_없으면_responses는_빈_목록이다() {
        when(assignee.getId()).thenReturn(ME);
        supplementRequest(5L, "[]");

        var request = supplementDetail().supplementRequests().get(0);

        assertThat(request.requestedItems()).isEmpty();
        assertThat(request.responses()).isEmpty();
    }

    @Test
    void 요청_자료_JSON을_파싱할_수_없으면_IllegalStateException이다() {
        when(assignee.getId()).thenReturn(ME);
        supplementRequest(5L, "not-json");

        assertThatThrownBy(this::supplementDetail).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 요청_자료가_null이면_빈_목록이다() {
        when(assignee.getId()).thenReturn(ME);
        supplementRequest(5L, null);

        assertThat(supplementDetail().supplementRequests().get(0).requestedItems()).isEmpty();
    }

    @Test
    void 답변의_증빙_버전이_없으면_IllegalStateException이다() {
        when(assignee.getId()).thenReturn(ME);
        supplementRequest(5L, "[]");
        SupplementResponse reply = mock(SupplementResponse.class);
        when(reply.getId()).thenReturn(70L);
        when(reply.getSupplementRequestId()).thenReturn(5L);
        when(reply.getEvidenceVersionIds()).thenReturn("[300]");
        when(supplementResponses.findAllBySupplementRequest_IdInOrderBySubmittedAtAsc(List.of(5L)))
                .thenReturn(List.of(reply));
        when(evidenceVersions.findAllById(List.of(300L))).thenReturn(List.of());

        assertThatThrownBy(this::supplementDetail).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("70").hasMessageContaining("300");
    }

    private Decision decision(long id, long applicationId, int versionNo, String amount, Long previousId) {
        Application application = mock(Application.class);
        when(application.getId()).thenReturn(applicationId);
        Decision decision = mock(Decision.class);
        when(decision.getId()).thenReturn(id);
        when(decision.getApplication()).thenReturn(application);
        when(decision.getVersionNo()).thenReturn(versionNo);
        when(decision.getDecisionType()).thenReturn("APPROVE");
        when(decision.getReason()).thenReturn("내부 사유");
        when(decision.getNoticeText()).thenReturn("고객 안내 문구");
        when(decision.getAmount()).thenReturn(amount == null ? null : new BigDecimal(amount));
        when(decision.getDecidedAt()).thenReturn(LocalDateTime.of(2026, 12, 5, 9, 0));
        when(decision.getPreviousDecisionId()).thenReturn(previousId);
        return decision;
    }

    @Test
    void DECISIONS는_신청별_결정을_금액과_안내문과_함께_준다() {
        when(assignee.getId()).thenReturn(ME);
        Decision corrected = decision(12L, 3L, 2, "500000", 11L);
        Decision first = decision(11L, 3L, 1, null, null);
        when(decisions.findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(INCIDENT_ID))
                .thenReturn(List.of(corrected, first));

        var result = service.getDetail(INCIDENT_ID, ME, Set.of("DECISIONS"), null, null, null).decisions();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).decisionId()).isEqualTo(12L);
        assertThat(result.get(0).applicationId()).isEqualTo(3L);
        assertThat(result.get(0).versionNo()).isEqualTo(2);
        assertThat(result.get(0).decisionType()).isEqualTo("APPROVE");
        assertThat(result.get(0).noticeText()).isEqualTo("고객 안내 문구");
        assertThat(result.get(0).reason()).isEqualTo("내부 사유");
        assertThat(result.get(0).amount()).isEqualTo(500000L);
        assertThat(result.get(0).previousDecisionId()).isEqualTo(11L);
        assertThat(result.get(0).decidedAt()).isEqualTo(LocalDateTime.of(2026, 12, 5, 9, 0));
        assertThat(result.get(1).amount()).isNull();
        assertThat(result.get(1).previousDecisionId()).isNull();
    }

    @Test
    void include에_DECISIONS가_없으면_결정을_조회하지_않는다() {
        when(assignee.getId()).thenReturn(ME);

        assertThat(detail().decisions()).isEmpty();

        verify(decisions, never()).findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(any());
    }

    @Test
    void 담당자가_아니면_DECISIONS를_요청해도_빈_목록이다() {
        when(assignee.getId()).thenReturn(ME + 1);

        var result = service.getDetail(INCIDENT_ID, ME, Set.of("DECISIONS"), null, null, null);

        assertThat(result.decisions()).isEmpty();
        verify(decisions, never()).findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(any());
    }

    @Test
    void 사건_요약에_종결_시각을_담는다() {
        when(assignee.getId()).thenReturn(ME);
        when(incident.getClosedAt()).thenReturn(LocalDateTime.of(2026, 12, 5, 10, 0));

        assertThat(detail().incident().closedAt()).isEqualTo(LocalDateTime.of(2026, 12, 5, 10, 0));
    }
}
