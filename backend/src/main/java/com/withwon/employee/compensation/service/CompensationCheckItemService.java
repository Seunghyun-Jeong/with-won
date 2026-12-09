package com.withwon.employee.compensation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.bank.BankSecurityEventRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.review.ReviewHistory;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.domain.transaction.CompensationTransactionProjection;
import com.withwon.domain.transaction.CounterpartyType;
import com.withwon.domain.transaction.TransactionChannel;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.compensation.controller.CheckItemLineResponse;
import com.withwon.employee.compensation.controller.CompensationCheckItemsResponse;
import com.withwon.employee.compensation.service.CompJudgeService.AccessRecord;
import com.withwon.employee.compensation.service.CompJudgeService.CaseTx;
import com.withwon.employee.compensation.service.CompJudgeService.WarningRecord;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.MaskLabelStore;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;

/**
 * 자율배상 점검 항목 및 근거 조회(EMP-28, 직원-35, 36). CompJudgeService(판정 규칙)는 이미 있고 이 서비스가 실 데이터를 모아 넘기는 입구다.
 *
 * <p>access(기기/원격 접속 기록)는 bank_security_events(직원-20)에서 {@link AccessRecords}로 읽는다. 기록이 없는 거래는 UNKNOWN이다.
 * warning(의심거래 안내 응답)은 아직 읽지 않아 UNKNOWN으로 둔다. CompJudgeService는 UNKNOWN을 "아직 모름 → NEEDS_CHECK"로
 * 다뤄 거짓 판정을 내지 않는다.
 *
 * <p>customerAnswers는 고객이 점검 항목별로 답하는 화면/스키마가 아직 없어서, 신청서 제출본(form_data)의 키 중
 * 점검 항목 코드와 같은 키만 뽑아 답으로 쓴다. 지금은 그런 키가 없을 사건이 대부분이라 보통 빈 맵이 된다.
 */
@Service
public class CompensationCheckItemService {

    private final ApplicationRepository applications;
    private final ApplicationFormVersionRepository formVersions;
    private final EmployeeIncidentAccessService access;
    private final IncidentRepository incidents;
    private final TransactionRepository transactions;
    private final AnalysisQueryService analysisQuery;
    private final MaskLabelStore maskLabels;
    private final CompJudgeService judge;
    private final ObjectMapper objectMapper;
    private final ReviewHistory history;
    private final BankSecurityEventRepository securityEvents;

    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";
    private static final Set<String> CODES = CheckItems.ALL.stream().map(CheckItem::code).collect(java.util.stream.Collectors.toSet());
    private static final Map<String, CheckItem> BY_CODE = CheckItems.ALL.stream()
            .collect(java.util.stream.Collectors.toMap(CheckItem::code, item -> item));

    public CompensationCheckItemService(ApplicationRepository applications, ApplicationFormVersionRepository formVersions,
            EmployeeIncidentAccessService access, IncidentRepository incidents, TransactionRepository transactions,
            AnalysisQueryService analysisQuery, MaskLabelStore maskLabels, CompJudgeService judge, ObjectMapper objectMapper,
            ReviewHistory history, BankSecurityEventRepository securityEvents) {
        this.applications = applications;
        this.formVersions = formVersions;
        this.access = access;
        this.incidents = incidents;
        this.transactions = transactions;
        this.analysisQuery = analysisQuery;
        this.maskLabels = maskLabels;
        this.judge = judge;
        this.objectMapper = objectMapper;
        this.history = history;
        this.securityEvents = securityEvents;
    }

    @Transactional
    public CompensationCheckItemsResponse get(Long employeeId, Long applicationId) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ReviewTargetNotFoundException("신청서를 찾을 수 없습니다: " + applicationId));
        Incident incident = access.getAssignedIncident(employeeId, application.getIncident().getId());

        Judged judged = judge(incident, applicationId);
        List<CheckItemLineResponse> checkItems = judged.result().lines().stream()
                .map(line -> toResponse(line, judged.incidentTransactionIds(), judged.saved()))
                .toList();

        return new CompensationCheckItemsResponse(CheckItems.SCHEMA_VERSION, checkItems, judged.answers());
    }

    /**
     * 사건의 실효 판정: 해당(APPLIES)인 점검 항목 코드. 항목(targetId)마다 담당자 확정값이 있으면 그것, 없으면 화면의 AI 제안값
     * ({@link #suggestionOf})이다. 거래 단위 항목은 거래 하나라도 해당이면 코드가 들어간다. NEEDS_CHECK와 NOT_APPLIES는 넣지 않는다.
     * 자율배상 신청이 없으면 빈 집합이다. 담당자 확인은 호출하는 쪽이 한다. 비슷한 사례 비교가 현재 사건의 판정으로 쓴다.
     */
    @Transactional
    public EffectiveJudgement effective(long incidentId) {
        Application application = applications.findAllByIncident_IdOrderByIdAsc(incidentId).stream()
                .filter(a -> APPLICATION_TYPE_COMPENSATION.equals(a.getApplicationType())).findFirst().orElse(null);
        if (application == null) {
            return new EffectiveJudgement(Set.of(), false);
        }
        Judged judged = judge(application.getIncident(), application.getId());
        Set<String> applied = new TreeSet<>();
        boolean usesSuggestion = false;
        for (CompJudgeService.Line line : judged.result().lines()) {
            Long incidentTransactionId = line.txId() == null ? null : judged.incidentTransactionIds().get(line.txId());
            CompJudgeService.Status confirmed = judged.saved().get(CompensationCheckResults.targetId(line.itemCode(), incidentTransactionId));
            CompJudgeService.Status effective = confirmed != null ? confirmed : suggestionOf(BY_CODE.get(line.itemCode()), line);
            if (effective == CompJudgeService.Status.APPLIES) {
                applied.add(line.itemCode());
                usesSuggestion |= confirmed == null;
            }
        }
        return new EffectiveJudgement(applied, usesSuggestion);
    }

    /** 실효 판정의 해당 항목 코드(코드 순)와, 그중 담당자 확정 없이 제안값을 쓴 항목이 있는지 */
    public record EffectiveJudgement(Set<String> appliedItemCodes, boolean usesSuggestion) {
    }

    private record Judged(CompJudgeService.Result result, Map<Long, Long> incidentTransactionIds,
            Map<String, CompJudgeService.Status> saved, Map<String, String> answers) {
    }

    private Judged judge(Incident incident, Long applicationId) {
        List<TagItem> tags = analysisQuery.tags(incident.getId());
        List<MaskLabel> labels = maskLabels.labels(incident.getId());
        List<CompensationTransactionProjection> confirmed = transactions.findConfirmedForCompensation(incident.getId());
        Map<Long, AccessRecord> accessRecords = AccessRecords.byTransaction(
                securityEvents.findAllByCustomerIdOrderByOccurredAtAsc(incident.getCustomer().getId()));
        List<CaseTx> txs = confirmed.stream()
                .map(projection -> toCaseTx(projection, accessRecords.getOrDefault(projection.getTransactionId(), AccessRecord.UNKNOWN)))
                .toList();
        Map<Long, Long> incidentTransactionIds = confirmed.stream().collect(java.util.stream.Collectors.toMap(
                CompensationTransactionProjection::getTransactionId, CompensationTransactionProjection::getIncidentTransactionId));
        Map<String, CompJudgeService.Status> saved = CompensationCheckResults.latest(history, incident.getId());
        Map<String, String> answers = readAnswers(applicationId);
        List<LocalDateTime> otherIncidentSubmittedAt = incidents.findAllByCustomer_IdOrderByCreatedAtDescIdDesc(
                        incident.getCustomer().getId()).stream()
                .filter(other -> !other.getId().equals(incident.getId()) && other.getSubmittedAt() != null)
                .map(Incident::getSubmittedAt)
                .toList();
        return new Judged(judge.judge(CheckItems.ALL, tags, answers, txs, labels, otherIncidentSubmittedAt),
                incidentTransactionIds, saved, answers);
    }

    private CheckItemLineResponse toResponse(CompJudgeService.Line line, Map<Long, Long> incidentTransactionIds,
            Map<String, CompJudgeService.Status> saved) {
        Long incidentTransactionId = line.txId() == null ? null : incidentTransactionIds.get(line.txId());
        CompJudgeService.Status employeeStatus = saved.get(CompensationCheckResults.targetId(line.itemCode(), incidentTransactionId));
        CheckItem item = BY_CODE.get(line.itemCode());
        return CheckItemLineResponse.from(item, line, incidentTransactionId, suggestionOf(item, line).name(),
                employeeStatus == null ? null : employeeStatus.name());
    }

    /**
     * 직원 화면에 보여 줄 AI 제안. 문진 없이 서류와 거래 기록만으로 심사하므로 확인 필요 없이 해당/비해당으로만 낸다.
     * 판정 규칙(CompJudgeService)은 "서류에 없음 ≠ 하지 않음"이라 NEEDS_CHECK를 내지만, 화면 제안에서는 근거가 없으면 비해당으로 본다.
     * 담당자 판단 항목(소송, 화해, 수사 결과 등)처럼 AI가 볼 자료가 없는 항목도 비해당으로 시작하고 담당자가 바꾼다.
     * 배상액 계산은 해당(APPLIES)만 제외하므로 NEEDS_CHECK를 비해당으로 보여도 계산 결과는 같다.
     * 직접 이체 지시(DOC_RECORD)도 예외 없이 같다. 원격 기록이 있거나 기록이 없는 거래는 근거가 있어도 비해당으로 시작하고 담당자가 바꾼다.
     * 직접 이체가 아닌데 해당으로 제안되면 피해자가 억울해지기 때문이다(12-09 결정).
     */
    static CompJudgeService.Status suggestionOf(CheckItem item, CompJudgeService.Line line) {
        if (line.status() != CompJudgeService.Status.NEEDS_CHECK) return line.status();
        return CompJudgeService.Status.NOT_APPLIES;
    }

    private CaseTx toCaseTx(CompensationTransactionProjection projection, AccessRecord access) {
        return new CaseTx(projection.getTransactionId(), projection.getCounterpartyAccount(), projection.getAmount(),
                projection.getOccurredAt(), enumOrNull(TransactionChannel.class, projection.getChannel()),
                enumOrNull(CounterpartyType.class, projection.getCounterpartyType()), access, WarningRecord.UNKNOWN);
    }

    private <E extends Enum<E>> E enumOrNull(Class<E> type, String value) {
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private Map<String, String> readAnswers(Long applicationId) {
        var latest = formVersions.findTopByApplication_IdOrderByVersionNoDesc(applicationId);
        if (latest.isEmpty()) {
            return Map.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(latest.get().getFormData());
        } catch (Exception exception) {
            throw new IllegalStateException("Stored form_data is not valid JSON.", exception);
        }
        Map<String, String> answers = new LinkedHashMap<>();
        if (root.isObject()) {
            root.fields().forEachRemaining(entry -> {
                if (CODES.contains(entry.getKey()) && entry.getValue().isTextual()) {
                    answers.put(entry.getKey(), entry.getValue().asText());
                }
            });
        }
        return answers;
    }
}
