package com.withwon.employee.compensation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.compensation.CompensationCalculation;
import com.withwon.domain.compensation.CompensationCalculationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.refund.RefundCompletionService;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import com.withwon.domain.transaction.CompensationTargetTransaction;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.controller.CalculateCompensationRequest;
import com.withwon.employee.compensation.controller.CalculateCompensationResponse;
import com.withwon.employee.review.service.ReviewTestFixtures;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CompensationCalculationServiceTest {

    private static final long EMPLOYEE = 7L;
    private static final long APPLICATION = 20L;
    private static final long INCIDENT = 1L;

    private final ReviewTestFixtures.InMemoryReviews reviews = new ReviewTestFixtures.InMemoryReviews();
    private final CompensationCalculationService service;

    CompensationCalculationServiceTest() {
        ApplicationRepository applications = mock(ApplicationRepository.class);
        EmployeeIncidentAccessService access = mock(EmployeeIncidentAccessService.class);
        TransactionRepository transactions = mock(TransactionRepository.class);
        RefundResultRecordRepository refundResults = mock(RefundResultRecordRepository.class);
        RefundCompletionService refundCompletion = mock(RefundCompletionService.class);
        CompensationCalculationRepository calculations = mock(CompensationCalculationRepository.class);

        Incident incident = mock(Incident.class);
        when(incident.getId()).thenReturn(INCIDENT);
        when(incident.getVersion()).thenReturn(3L);
        Application application = mock(Application.class);
        when(application.getIncident()).thenReturn(incident);
        when(application.getApplicationType()).thenReturn("COMPENSATION");
        when(applications.findById(APPLICATION)).thenReturn(Optional.of(application));
        when(access.getAssignedIncident(EMPLOYEE, INCIDENT)).thenReturn(incident);
        when(refundCompletion.isSatisfied(INCIDENT)).thenReturn(true);
        when(calculations.findTopByApplication_IdOrderByVersionNoDesc(APPLICATION)).thenReturn(Optional.empty());
        when(calculations.save(any(CompensationCalculation.class))).thenAnswer(call -> call.getArgument(0));

        // 계좌 A 670만(거래 두 건), B 500만, C 300만. 환급 201만, 150만, 90만(각 피해액의 30%)
        List<CompensationTargetTransaction> targets = List.of(
                tx(101L, "6000000", "A"), tx(102L, "700000", "A"), tx(103L, "5000000", "B"), tx(104L, "3000000", "C"));
        List<RefundResultRecord> refunds = List.of(refund("A", "2010000"), refund("B", "1500000"), refund("C", "900000"));
        when(transactions.findConfirmedCompensationTargets(INCIDENT)).thenReturn(targets);
        when(refundResults.findAllByIncident_IdOrderByVersionNoDesc(INCIDENT)).thenReturn(refunds);

        service = new CompensationCalculationService(applications, access, transactions, refundResults,
                refundCompletion, reviews.history, calculations, new ObjectMapper());
    }

    private static CompensationTargetTransaction tx(long incidentTransactionId, String amount, String account) {
        CompensationTargetTransaction tx = mock(CompensationTargetTransaction.class);
        when(tx.getIncidentTransactionId()).thenReturn(incidentTransactionId);
        when(tx.getAmount()).thenReturn(new BigDecimal(amount));
        when(tx.getCounterpartyBank()).thenReturn("BANK");
        when(tx.getCounterpartyAccount()).thenReturn(account);
        return tx;
    }

    private static RefundResultRecord refund(String account, String amount) {
        RefundResultRecord refund = mock(RefundResultRecord.class);
        when(refund.getFraudBankCode()).thenReturn("BANK");
        when(refund.getFraudAccountNumber()).thenReturn(account);
        when(refund.getRefundAmount()).thenReturn(new BigDecimal(amount));
        return refund;
    }

    private void save(String targetId, String status) {
        reviews.history.record(INCIDENT, EMPLOYEE, CompensationCheckResults.REVIEW_TYPE, status, "사유", targetId,
                Map.of("employeeResult", status), null);
    }

    private CalculateCompensationResponse calculate() {
        return service.calculate(EMPLOYEE, APPLICATION, new CalculateCompensationRequest(new BigDecimal("30"), 3L));
    }

    @Test
    void 저장한_점검_결과가_없으면_확정_피해액_전체가_배상_대상이다() {
        CalculateCompensationResponse response = calculate();

        assertThat(response.eligibleAmount()).isEqualTo(14_700_000L);
        assertThat(response.allocatedRefund()).isEqualTo(4_410_000L);
        assertThat(response.baseAmount()).isEqualTo(10_290_000L);
    }

    @Test
    void 거래_범위_제외_항목이_해당이면_그_거래만_빠지고_환급금_배분도_줄어든다() {
        save("EX_SELF_ORDER-104", "APPLIES");

        CalculateCompensationResponse response = calculate();

        assertThat(response.eligibleAmount()).isEqualTo(11_700_000L);
        assertThat(response.allocatedRefund()).isEqualTo(3_510_000L);
        assertThat(response.baseAmount()).isEqualTo(8_190_000L);
        assertThat(response.compensationAmount()).isEqualTo(2_457_000L);
        assertThat(response.accountCalculations().get(2).damageAmount()).isEqualTo(3_000_000L);
        assertThat(response.accountCalculations().get(2).targetAmount()).isZero();
        assertThat(response.accountCalculations().get(2).allocatedRefund()).isZero();
    }

    @Test
    void 같은_계좌의_거래_하나만_제외하면_그_계좌의_나머지_거래는_대상이다() {
        save("EX_SELF_ORDER-102", "APPLIES");

        CalculateCompensationResponse response = calculate();

        assertThat(response.accountCalculations().get(0).targetAmount()).isEqualTo(6_000_000L);
        assertThat(response.eligibleAmount()).isEqualTo(14_000_000L);
    }

    @Test
    void 사건_범위_제외_항목이_해당이면_배상_대상은_0원이다() {
        save("EX_FAMILY", "APPLIES");

        CalculateCompensationResponse response = calculate();

        assertThat(response.eligibleAmount()).isZero();
        assertThat(response.allocatedRefund()).isZero();
        assertThat(response.baseAmount()).isZero();
        assertThat(response.compensationAmount()).isZero();
    }

    @Test
    void 과실_해당과_제외_확인필요와_제외_비해당은_빼지_않는다() {
        save("FT_GAVE_ID", "APPLIES");
        save("FT_NO_LOCK-104", "APPLIES");
        save("EX_SELF_ORDER-104", "NEEDS_CHECK");
        save("EX_WARNED-103", "NOT_APPLIES");
        save("EX_FAMILY", "NEEDS_CHECK");

        CalculateCompensationResponse response = calculate();

        assertThat(response.eligibleAmount()).isEqualTo(14_700_000L);
    }
}
