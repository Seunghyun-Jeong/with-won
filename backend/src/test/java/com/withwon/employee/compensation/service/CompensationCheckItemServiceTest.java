package com.withwon.employee.compensation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.application.Application;
import com.withwon.domain.bank.BankSecurityEvent;
import com.withwon.domain.bank.BankSecurityEventRepository;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.transaction.CompensationTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.controller.CheckItemLineResponse;
import com.withwon.employee.review.service.ReviewTestFixtures;
import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.MaskLabelStore;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CompensationCheckItemServiceTest {

    private static final long EMPLOYEE = 7L;
    private static final long APPLICATION = 20L;
    private static final long INCIDENT = 1L;
    private static final long TRANSACTION = 500L;
    private static final long INCIDENT_TRANSACTION = 900L;

    private final ReviewTestFixtures.InMemoryReviews reviews = new ReviewTestFixtures.InMemoryReviews();
    private final CompensationCheckItemService service;
    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final AnalysisQueryService analysisQuery = mock(AnalysisQueryService.class);
    private final BankSecurityEventRepository securityEvents = mock(BankSecurityEventRepository.class);

    CompensationCheckItemServiceTest() {
        ApplicationFormVersionRepository formVersions = mock(ApplicationFormVersionRepository.class);
        EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        TransactionRepository transactions = mock(TransactionRepository.class);
        MaskLabelStore maskLabels = mock(MaskLabelStore.class);

        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(INCIDENT);
        when(incident.getCustomer()).thenReturn(mock(Customer.class));
        Application application = mock(Application.class);
        when(application.getIncident()).thenReturn(incident);
        when(application.getId()).thenReturn(APPLICATION);
        when(application.getApplicationType()).thenReturn("COMPENSATION");
        when(applications.findById(APPLICATION)).thenReturn(Optional.of(application));
        when(applications.findAllByIncident_IdOrderByIdAsc(INCIDENT)).thenReturn(List.of(application));
        when(access.getAssignedIncident(EMPLOYEE, INCIDENT)).thenReturn(incident);
        when(formVersions.findTopByApplication_IdOrderByVersionNoDesc(APPLICATION)).thenReturn(Optional.empty());
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of());
        when(maskLabels.labels(INCIDENT)).thenReturn(List.of());
        when(incidents.findAllByCustomer_IdOrderByCreatedAtDescIdDesc(null)).thenReturn(List.of());

        CompensationTransactionProjection tx = mock(CompensationTransactionProjection.class);
        when(tx.getTransactionId()).thenReturn(TRANSACTION);
        when(tx.getIncidentTransactionId()).thenReturn(INCIDENT_TRANSACTION);
        when(tx.getAmount()).thenReturn(new BigDecimal("1000000"));
        when(tx.getOccurredAt()).thenReturn(LocalDateTime.of(2026, 11, 1, 10, 0));
        when(tx.getCounterpartyAccount()).thenReturn("110-111");
        when(transactions.findConfirmedForCompensation(INCIDENT)).thenReturn(List.of(tx));

        service = new CompensationCheckItemService(applications, formVersions, access, incidents, transactions,
                analysisQuery, maskLabels, new CompJudgeService(), new ObjectMapper(), reviews.history, securityEvents);
    }

    private void save(String targetId, String status) {
        reviews.history.record(INCIDENT, EMPLOYEE, CompensationCheckResults.REVIEW_TYPE, status, "사유", targetId,
                Map.of("employeeResult", status), null);
    }

    private CheckItemLineResponse line(List<CheckItemLineResponse> lines, String itemCode, boolean txScope) {
        return lines.stream().filter(l -> l.itemCode().equals(itemCode) && (l.transactionId() != null) == txScope)
                .findFirst().orElseThrow();
    }

    @Test
    void 저장한_결과는_사건_범위와_거래_범위_줄의_employeeStatus로_나온다() {
        save("EX_PRIOR_RELIEF", "APPLIES");
        save("EX_CARD-" + INCIDENT_TRANSACTION, "NOT_APPLIES");

        List<CheckItemLineResponse> lines = service.get(EMPLOYEE, APPLICATION).checkItems();

        assertThat(line(lines, "EX_PRIOR_RELIEF", false).employeeStatus()).isEqualTo("APPLIES");
        assertThat(line(lines, "EX_CARD", true).employeeStatus()).isEqualTo("NOT_APPLIES");
        assertThat(line(lines, "EX_FACE", true).employeeStatus()).isNull();
    }

    @Test
    void 같은_대상을_다시_저장하면_최신_결과가_나온다() {
        save("EX_PRIOR_RELIEF", "APPLIES");
        save("EX_PRIOR_RELIEF", "NOT_APPLIES");

        List<CheckItemLineResponse> lines = service.get(EMPLOYEE, APPLICATION).checkItems();

        assertThat(line(lines, "EX_PRIOR_RELIEF", false).employeeStatus()).isEqualTo("NOT_APPLIES");
    }

    @Test
    void 거래_줄에는_incidentTransactionId가_붙고_사건_범위_줄은_null이다() {
        List<CheckItemLineResponse> lines = service.get(EMPLOYEE, APPLICATION).checkItems();

        CheckItemLineResponse txLine = line(lines, "EX_CARD", true);
        assertThat(txLine.transactionId()).isEqualTo(TRANSACTION);
        assertThat(txLine.incidentTransactionId()).isEqualTo(INCIDENT_TRANSACTION);
        assertThat(line(lines, "EX_PRIOR_RELIEF", false).incidentTransactionId()).isNull();
    }

    // 화면 AI 제안은 확인 필요 없이 해당/비해당이다. 담당자 판단 항목도 비해당으로 시작한다.
    @Test
    void AI_제안은_확인_필요_없이_근거가_없으면_비해당이다() {
        var docItem = com.withwon.integration.ai.dto.CheckItems.ALL.stream().filter(i -> i.code().equals("FT_GAVE_ID")).findFirst().orElseThrow();
        var selfOrder = com.withwon.integration.ai.dto.CheckItems.ALL.stream().filter(i -> i.code().equals("EX_SELF_ORDER")).findFirst().orElseThrow();
        var lawsuit = com.withwon.integration.ai.dto.CheckItems.ALL.stream().filter(i -> i.code().equals("EX_LAWSUIT")).findFirst().orElseThrow();
        var tag = new com.withwon.integration.ai.dto.TagItem("EX_SELF_ORDER", selfOrder.kind(), null);

        assertThat(CompensationCheckItemService.suggestionOf(docItem, line("FT_GAVE_ID", CompJudgeService.Status.NEEDS_CHECK, List.of())))
                .isEqualTo(CompJudgeService.Status.NOT_APPLIES);
        assertThat(CompensationCheckItemService.suggestionOf(docItem, line("FT_GAVE_ID", CompJudgeService.Status.APPLIES, List.of())))
                .isEqualTo(CompJudgeService.Status.APPLIES);
        // 직접 이체도 판정이 NEEDS_CHECK면 근거 태그가 있어도 비해당으로 시작한다(원격이거나 기록이 없는 거래).
        assertThat(CompensationCheckItemService.suggestionOf(selfOrder, line("EX_SELF_ORDER", CompJudgeService.Status.NEEDS_CHECK, List.of(tag))))
                .isEqualTo(CompJudgeService.Status.NOT_APPLIES);
        assertThat(CompensationCheckItemService.suggestionOf(selfOrder, line("EX_SELF_ORDER", CompJudgeService.Status.NEEDS_CHECK, List.of())))
                .isEqualTo(CompJudgeService.Status.NOT_APPLIES);
        assertThat(CompensationCheckItemService.suggestionOf(lawsuit, line("EX_LAWSUIT", CompJudgeService.Status.NEEDS_CHECK, List.of())))
                .isEqualTo(CompJudgeService.Status.NOT_APPLIES);
    }

    // ---- 실효 판정: 담당자 확정값 우선, 없으면 제안값. 해당(APPLIES)인 항목 코드만 낸다 ----

    private static com.withwon.integration.ai.dto.TagItem verifiedTag(String itemCode) {
        var kind = com.withwon.integration.ai.dto.CheckItems.ALL.stream().filter(i -> i.code().equals(itemCode)).findFirst().orElseThrow().kind();
        var finding = new com.withwon.integration.ai.dto.FindingText("근거 있는 행위", "근거 있는 행위",
                com.withwon.integration.ai.dto.EvidenceStatus.VERIFIED, List.of(), List.of(), List.of());
        return new com.withwon.integration.ai.dto.TagItem(itemCode, kind, finding);
    }

    private static TagItem selfOrderTag() {
        var kind = com.withwon.integration.ai.dto.CheckItems.ALL.stream().filter(i -> i.code().equals("EX_SELF_ORDER")).findFirst().orElseThrow().kind();
        var finding = new com.withwon.integration.ai.dto.FindingText("1,000,000원을 직접 이체함", "1,000,000원을 직접 이체함",
                com.withwon.integration.ai.dto.EvidenceStatus.VERIFIED, List.of(), List.of(), List.of());
        return new TagItem("EX_SELF_ORDER", kind, finding);
    }

    private String selfOrderSuggestion() {
        return line(service.get(EMPLOYEE, APPLICATION).checkItems(), "EX_SELF_ORDER", true).suggestedStatus();
    }

    @Test
    void 직접_이체_근거가_있고_일반_로그인_기록이면_해당으로_제안한다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(selfOrderTag()));
        when(securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(any()))
                .thenReturn(List.of(AccessRecordsTest.event(TRANSACTION, "LOGIN", AccessRecordsTest.data(false, false))));

        assertThat(selfOrderSuggestion()).isEqualTo("APPLIES");
    }

    @Test
    void 직접_이체_근거가_있어도_원격_접속_기록이면_비해당으로_제안한다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(selfOrderTag()));
        when(securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(any()))
                .thenReturn(List.of(AccessRecordsTest.event(TRANSACTION, "LOGIN", AccessRecordsTest.data(false, true))));

        assertThat(selfOrderSuggestion()).isEqualTo("NOT_APPLIES");
    }

    @Test
    void 직접_이체_근거가_있어도_접속_기록이_없으면_비해당으로_제안한다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(selfOrderTag()));
        when(securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(any())).thenReturn(List.of());

        assertThat(selfOrderSuggestion()).isEqualTo("NOT_APPLIES");
    }

    @Test
    void 확정값이_없으면_제안값으로_해당_항목만_낸다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(verifiedTag("FT_GAVE_ID")));

        var effective = service.effective(INCIDENT);

        assertThat(effective.appliedItemCodes()).containsExactly("FT_GAVE_ID");
        assertThat(effective.usesSuggestion()).isTrue();
    }

    @Test
    void 담당자_확정값이_제안값을_덮는다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(verifiedTag("FT_GAVE_ID"), verifiedTag("FT_SMISHING_LINK")));
        save("FT_GAVE_ID", "NOT_APPLIES");
        save("FT_NO_LOCK", "APPLIES");

        var effective = service.effective(INCIDENT);

        assertThat(effective.appliedItemCodes()).containsExactly("FT_NO_LOCK", "FT_SMISHING_LINK");
        assertThat(effective.usesSuggestion()).isTrue();
    }

    @Test
    void 해당_항목이_모두_확정값이면_제안값을_쓰지_않은_것이다() {
        when(analysisQuery.tags(INCIDENT)).thenReturn(List.of(verifiedTag("FT_GAVE_ID")));
        save("FT_GAVE_ID", "APPLIES");

        var effective = service.effective(INCIDENT);

        assertThat(effective.appliedItemCodes()).containsExactly("FT_GAVE_ID");
        assertThat(effective.usesSuggestion()).isFalse();
    }

    @Test
    void 확인_필요와_비해당은_해당_항목에_넣지_않는다() {
        save("EX_LAWSUIT", "NEEDS_CHECK");
        save("EX_FAMILY", "NOT_APPLIES");

        assertThat(service.effective(INCIDENT).appliedItemCodes()).isEmpty();
    }

    @Test
    void 거래_단위_항목은_거래_하나라도_해당이면_코드가_들어간다() {
        save("EX_CARD-" + INCIDENT_TRANSACTION, "APPLIES");

        assertThat(service.effective(INCIDENT).appliedItemCodes()).containsExactly("EX_CARD");
    }

    @Test
    void 자율배상_신청이_없으면_빈_집합이다() {
        when(applications.findAllByIncident_IdOrderByIdAsc(INCIDENT)).thenReturn(List.of());
        save("FT_NO_LOCK", "APPLIES");

        var effective = service.effective(INCIDENT);

        assertThat(effective.appliedItemCodes()).isEmpty();
        assertThat(effective.usesSuggestion()).isFalse();
    }

    private static CompJudgeService.Line line(String code, CompJudgeService.Status status, List<com.withwon.integration.ai.dto.TagItem> tags) {
        return new CompJudgeService.Line(code, null, status, false, tags, null, null);
    }
}
