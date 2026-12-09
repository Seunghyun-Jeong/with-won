package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiAnalysisVersionRepository;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.ai.MaskingStatus;
import com.withwon.domain.bank.BankSecurityEvent;
import com.withwon.domain.bank.BankSecurityEventRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.incident.FraudMethod;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.BankTransaction;
import com.withwon.domain.timeline.TimelineEventRepository;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

// EMP-05의 사건 분류 고르기: 수법은 결과가 있는 가장 최근 FRAUD_TYPE 작업, 수단은 가장 최근 TAGGING 결과의 근거 있는 태그
class AnalysisFraudTypeTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 8, 10, 0);
    private static final long INCIDENT = 1L;

    private final AiJobRepository jobs = mock(AiJobRepository.class);
    private final AiAnalysisVersionRepository analyses = mock(AiAnalysisVersionRepository.class);
    private final IncidentTransactionRepository incidentTransactions = mock(IncidentTransactionRepository.class);
    private final BankSecurityEventRepository securityEvents = mock(BankSecurityEventRepository.class);
    private final AnalysisQueryService service = new AnalysisQueryService(jobs, analyses,
            mock(TimelineEventRepository.class), mock(AiEvidenceRepository.class), incidentTransactions, securityEvents);

    private static AiJob job(long id, JobType type, boolean done) {
        AiJob job = new AiJob(INCIDENT, type, "fp", "key-" + id, "{}", "hash");
        ReflectionTestUtils.setField(job, "id", id);
        if (done) {
            job.complete(MaskingStatus.DONE, null, null, AT);
        } else {
            job.fail(JobError.LLM_FORMAT, null, null, AT);
        }
        return job;
    }

    private static AiAnalysisVersion row(long id, long jobId, String data) {
        AiAnalysisVersion row = new AiAnalysisVersion(INCIDENT, jobId, 1, 0L, data);
        ReflectionTestUtils.setField(row, "id", id);
        return row;
    }

    private static String fraud(FraudType type, String reason) {
        return "{\"type\":\"FRAUD_TYPE\",\"fraudType\":\"" + type.name() + "\",\"reason\":{\"text\":\"" + reason
                + "\",\"displayText\":\"" + reason + "\",\"status\":\"VERIFIED\",\"evidence\":[]}}";
    }

    private static String tag(String itemCode, String status) {
        return "{\"itemCode\":\"" + itemCode + "\",\"status\":\"" + status + "\"}";
    }

    private static String tagging(String... tags) {
        return "{\"type\":\"TAGGING\",\"tags\":[" + String.join(",", tags) + "]}";
    }

    private void stub(List<AiJob> all, AiAnalysisVersion... rows) {
        when(jobs.findAllByIncidentIdAndJobTypeIn(eq(INCIDENT), eq(JobType.ANALYSIS_TYPES))).thenReturn(all);
        when(analyses.findAllByAiJobIdIn(anyCollection())).thenAnswer(call -> {
            java.util.Collection<Long> ids = call.getArgument(0);
            return List.of(rows).stream().filter(r -> ids.contains(r.getAiJobId())).toList();
        });
    }

    @Test
    void 결과가_있는_가장_최근_수법과_근거_있는_태그의_수단을_준다() {
        stub(List.of(job(3, JobType.FRAUD_TYPE, true), job(5, JobType.FRAUD_TYPE, true), job(4, JobType.TAGGING, true)),
                row(30, 3, fraud(FraudType.LOAN_SCAM, "옛 결과")), row(50, 5, fraud(FraudType.AGENCY_IMPERSONATION, "검찰을 사칭했다")),
                row(40, 4, tagging(tag("FT_MALICIOUS_APP", "VERIFIED"), tag("FT_GAVE_ID", "NEEDS_CHECK"),
                        tag("FT_GAVE_PERSONAL", "NEEDS_CHECK"), tag("FT_SMISHING_LINK", "NO_EVIDENCE"))));

        IncidentAnalysis.FraudResult result = service.find(INCIDENT, null).fraudType();

        assertThat(result.stored().fraudType()).isEqualTo(FraudType.AGENCY_IMPERSONATION);
        assertThat(result.stored().reason()).isEqualTo("검찰을 사칭했다");
        assertThat(result.stored().finding()).contains("\"status\":\"VERIFIED\"");
        assertThat(result.methods()).containsExactly(FraudMethod.MALICIOUS_APP, FraudMethod.INFO_GIVEN);
        assertThat(result.outdated()).isFalse();
    }

    @Test
    void 최근_작업이_실패했으면_이전_성공_결과를_주고_outdated로_표시한다() {
        stub(List.of(job(3, JobType.FRAUD_TYPE, true), job(5, JobType.FRAUD_TYPE, false)),
                row(30, 3, fraud(FraudType.LOAN_SCAM, "대출을 미끼로 했다")));

        IncidentAnalysis.FraudResult result = service.find(INCIDENT, null).fraudType();

        assertThat(result.stored().fraudType()).isEqualTo(FraudType.LOAN_SCAM);
        assertThat(result.outdated()).isTrue();
        assertThat(result.methods()).isEmpty();
    }

    @Test
    void 성공한_결과가_없으면_null이다() {
        stub(List.of(job(5, JobType.FRAUD_TYPE, false)));
        assertThat(service.find(INCIDENT, null).fraudType()).isNull();

        stub(List.of());
        assertThat(service.find(INCIDENT, null).fraudType()).isNull();
    }

    @Test
    void 작업_목록에는_사건_분류_작업도_보인다() {
        stub(List.of(job(5, JobType.FRAUD_TYPE, false)));

        assertThat(service.find(INCIDENT, null).jobs()).singleElement()
                .satisfies(j -> assertThat(j.job().getJobType()).isEqualTo(JobType.FRAUD_TYPE));
    }

    private static final long CUSTOMER = 7L;

    private static IncidentTransaction incidentTx(long transactionId) {
        Customer customer = BeanUtils.instantiateClass(Customer.class);
        ReflectionTestUtils.setField(customer, "id", CUSTOMER);
        Incident incident = BeanUtils.instantiateClass(Incident.class);
        ReflectionTestUtils.setField(incident, "customer", customer);
        BankTransaction transaction = BeanUtils.instantiateClass(BankTransaction.class);
        ReflectionTestUtils.setField(transaction, "id", transactionId);
        IncidentTransaction tx = BeanUtils.instantiateClass(IncidentTransaction.class);
        ReflectionTestUtils.setField(tx, "incident", incident);
        ReflectionTestUtils.setField(tx, "transaction", transaction);
        return tx;
    }

    private static BankSecurityEvent event(long transactionId, boolean remote) {
        BankSecurityEvent event = BeanUtils.instantiateClass(BankSecurityEvent.class);
        ReflectionTestUtils.setField(event, "transactionId", transactionId);
        ReflectionTestUtils.setField(event, "eventType", "LOGIN");
        ReflectionTestUtils.setField(event, "eventData", "{\"newDevice\":false,\"remoteApp\":" + remote + "}");
        return event;
    }

    private List<FraudMethod> methodsWith(List<Long> incidentTxIds, BankSecurityEvent... events) {
        stub(List.of(job(5, JobType.FRAUD_TYPE, true), job(4, JobType.TAGGING, true)),
                row(50, 5, fraud(FraudType.AGENCY_IMPERSONATION, "검찰을 사칭했다")),
                row(40, 4, tagging(tag("EX_SELF_ORDER", "VERIFIED"))));
        when(incidentTransactions.findAllByIncident_IdOrderByIdAsc(INCIDENT))
                .thenReturn(incidentTxIds.stream().map(AnalysisFraudTypeTest::incidentTx).toList());
        when(securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(CUSTOMER)).thenReturn(List.of(events));
        return service.find(INCIDENT, null).fraudType().methods();
    }

    @Test
    void 원격_접속_기록이_있는_거래가_섞이면_수단에_원격_이체가_붙는다() {
        assertThat(methodsWith(List.of(10L, 11L), event(10L, false), event(11L, true)))
                .containsExactly(FraudMethod.SELF_TRANSFER, FraudMethod.REMOTE_TRANSFER);
    }

    @Test
    void 접속_기록이_모두_없음이면_원격_이체가_붙지_않는다() {
        assertThat(methodsWith(List.of(10L, 11L), event(10L, false), event(11L, false)))
                .containsExactly(FraudMethod.SELF_TRANSFER);
    }

    @Test
    void 접속_기록이_없으면_원격_이체가_붙지_않는다() {
        assertThat(methodsWith(List.of(10L, 11L))).containsExactly(FraudMethod.SELF_TRANSFER);
    }

    @Test
    void 다른_사건_거래의_원격_기록은_섞이지_않는다() {
        assertThat(methodsWith(List.of(10L), event(10L, false), event(99L, true)))
                .containsExactly(FraudMethod.SELF_TRANSFER);
    }

    @Test
    void 사건_분류_결과가_없으면_보안_이벤트를_읽지_않는다() {
        stub(List.of());
        assertThat(service.find(INCIDENT, null).fraudType()).isNull();
        org.mockito.Mockito.verifyNoInteractions(securityEvents);
    }
}
