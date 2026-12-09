package com.withwon.integration.ai.service;

import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.ai.AiJobRepository;
import com.withwon.domain.ai.ExtractionStatus;
import com.withwon.domain.ai.JobError;
import com.withwon.domain.ai.JobStatus;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.integration.ai.dto.CaseKnown;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 업로드 서류 사전 점검 상태 조회(피해-27). 업로드 응답은 바로 주고 점검은 작업 큐가 하므로, 고객 화면이 이 조회를 다시 불러 상태를 본다.
 * 상태는 큐 상태에서 정한다. 표를 더하지 않고 PRECHECK 작업의 result_data를 읽는다. 서류에서 읽은 칸 값은 저장하지 않고
 * 조회할 때 extracted_chunks로 계산하고(ConfirmationFields), 고객이 확인한 값은 서류 버전의 customer_confirmation에서 읽는다.
 * 거래 불일치 안내는 저장하지 않고 조회할 때마다 다시 비교한다. 고객이 칸을 고치거나 고른 거래를 나중에 바꿔도 안내가 맞게 하려는 것이다.
 * 고객이 확인한 서류는 이름과 피해자 계좌 안내도 확인 값으로 다시 비교한다. 그래도 세 안내 중 하나라도 남으면 고객이 확인해서 고쳤는데도
 * 다른 것이라 넘어가지 못하게 하고(CONFIRMED_MISMATCH), 확인 전 서류는 안내만 한다. 상태는 PASSED로 두어 값을 다시 고칠 수 있다.
 *
 * <p>동의 행이 없으면 모든 대상 서류가 NOT_CONSENTED다(READ가 만들어지지 않아 읽기 상태로는 알 수 없다). 읽기에서 글자가 없거나
 * 지원하지 않는 파일이면 BLOCKED(UNREADABLE)이다. 그 밖의 읽기 실패와 점검 작업 실패는 장애라 고객이 고칠 수 없어서 UNAVAILABLE이고,
 * 막지 않고 담당자가 확인한다. 내부 오류 내용은 고객에게 내보내지 않는다.
 * 읽기 실패나 점검이 끝나지 않은 서류도 값이 비어 있을 뿐 확인할 수 있어서, 고객이 직접 채워 확인하면 넘어갈 수 있다.
 */
@Service
public class UploadPrecheckQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<DocumentType> COMPARED_WITH_TRANSACTIONS =
            List.of(DocumentType.RELIEF_APPLICATION, DocumentType.INCIDENT_CONFIRMATION);

    private static final Set<String> MISMATCH_NOTICES = Set.of(PrecheckNotice.NAME_MISMATCH.name(),
            PrecheckNotice.VICTIM_ACCOUNT_MISMATCH.name(), PrecheckNotice.TRANSACTION_MISMATCH.name());

    private final IncidentRepository incidents;
    private final ApplicationConsentRepository consents;
    private final AiEvidenceRepository evidences;
    private final AiJobRepository jobs;
    private final TransactionRepository transactions;
    private final CaseKnownReader knownReader;
    @Value("${withwon.ai.job-queue.enabled:false}")
    private boolean queueEnabled = true;
    @Value("${withwon.ai.customer-precheck.enabled:false}")
    private boolean customerPrecheckEnabled;

    public UploadPrecheckQueryService(IncidentRepository incidents, ApplicationConsentRepository consents,
            AiEvidenceRepository evidences, AiJobRepository jobs,
            TransactionRepository transactions, CaseKnownReader knownReader) {
        this.incidents = incidents;
        this.consents = consents;
        this.evidences = evidences;
        this.jobs = jobs;
        this.transactions = transactions;
        this.knownReader = knownReader;
    }

    /** 고객 본인 사건이 아니면 IncidentNotFoundException(404)이다. */
    @Transactional(readOnly = true)
    public UploadPrecheckReport read(long customerId, long incidentId) {
        var incident = incidents.findByIdAndCustomer_Id(incidentId, customerId).orElseThrow(IncidentNotFoundException::new);
        boolean consented = customerPrecheckEnabled && !queueEnabled
                ? consents.existsByIncident_IdAndConsentTypeAndPolicyVersion(incidentId,
                        CustomerConsentPolicy.EXTERNAL_AI, CustomerConsentPolicy.EXTERNAL_AI_VERSION)
                : consents.existsByIncident_IdAndConsentType(incidentId, ConsentType.EXTERNAL_AI.name());
        List<EvidenceVersion> targets = evidences.findLatestVersions(incidentId).stream()
                .filter(UploadPrecheckService::isTarget).toList();
        Map<String, AiJob> jobByKey = new HashMap<>();
        jobs.findAllByRequestKeyIn(targets.stream().flatMap(v -> List.of(readKey(v), precheckKey(v)).stream()).toList())
                .forEach(j -> jobByKey.put(j.getRequestKey(), j));

        // 고객 정보는 확인한 서류의 이름과 피해자 계좌를 다시 비교할 때만 필요하다
        CaseKnown known = targets.stream().anyMatch(v -> v.getCustomerConfirmation() != null) ? knownReader.read(incidentId) : null;
        List<Item> items = new ArrayList<>();
        // 이체 비교는 같은 종류 서류를 합쳐서 하므로 비교 대상 서류의 값과 items 위치를 종류별로 모은다
        Map<DocumentType, List<Map<String, String>>> comparedValues = new EnumMap<>(DocumentType.class);
        Map<DocumentType, List<Integer>> comparedAt = new EnumMap<>(DocumentType.class);
        for (EvidenceVersion version : targets) {
            PrecheckVerdict verdict = consented ? verdict(version, jobByKey.get(readKey(version)), jobByKey.get(precheckKey(version)))
                    : verdict(PrecheckStatus.NOT_CONSENTED, PrecheckReason.NOT_CONSENTED,
                            "서류를 점검하려면 AI 처리에 동의해 주세요.");
            boolean canRun = queueEnabled || (customerPrecheckEnabled && incident.isDraft()
                    && "CUSTOMER".equals(version.getEvidenceFile().getClassificationSource()));
            if (!canRun && verdict.status() == PrecheckStatus.CHECKING) {
                verdict = PrecheckVerdict.unavailable();
            }
            CustomerConfirmation confirmation = CustomerConfirmation.fromJson(version.getCustomerConfirmation());
            DocumentType type = DocumentType.valueOf(version.getEvidenceFile().getDocumentType());
            List<ConfirmationField> fields = fields(version, jobByKey.get(precheckKey(version)));
            List<PrecheckMessage> notices = verdict.notices();
            if (confirmation != null && verdict.status().canProceed() && COMPARED_WITH_TRANSACTIONS.contains(type)) {
                notices = withConfirmedNotices(notices, type, confirmation, known);
            }
            if (verdict.status().canProceed() && COMPARED_WITH_TRANSACTIONS.contains(type)) {
                comparedValues.computeIfAbsent(type, k -> new ArrayList<>()).add(valuesOf(fields, confirmation));
                comparedAt.computeIfAbsent(type, k -> new ArrayList<>()).add(items.size());
            }
            items.add(new Item(version.getEvidenceFile().getId(), version.getId(), type.name(), verdict.status(),
                    verdict.status().canProceed() && confirmation != null, verdict.reasons(), notices, fields, confirmation));
        }
        if (!comparedValues.isEmpty()) {
            List<SelectedTransfer> selected = PrecheckAppInput.selectedTransfers(transactions.findSelectedOutgoing(incidentId));
            comparedValues.forEach((type, values) -> {
                List<Boolean> mismatches = UploadPrecheckService.transactionMismatches(type, values, selected);
                List<Integer> positions = comparedAt.get(type);
                for (int i = 0; i < positions.size(); i++) {
                    Item item = items.get(positions.get(i));
                    items.set(positions.get(i), new Item(item.evidenceFileId(), item.evidenceVersionId(), item.documentType(),
                            item.status(), item.canProceed(), item.reasons(), withTransactionNotice(item.notices(), mismatches.get(i)),
                            item.fields(), item.confirmation()));
                }
            });
        }
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.confirmation() != null && item.status().canProceed() && hasMismatchNotice(item.notices())) {
                items.set(i, withConfirmedMismatch(item));
            }
        }
        boolean canProceed = CustomerApplicationPreviewService.REQUIRED_DOCUMENTS.stream()
                        .allMatch(type -> items.stream().anyMatch(item -> item.documentType().equals(type.name())))
                && items.stream().allMatch(Item::canProceed);
        return new UploadPrecheckReport(consented, canProceed, items);
    }

    /**
     * 서류 버전 하나의 확인 칸: OCR 줄 + 그 버전 PRECHECK 결과의 LLM 이체(ConfirmationFields). 담당자 화면(ReviewDataService)이 고객 확인 값과
     * 비교할 OCR 값도 이것을 써서 고객 조회와 같은 칸을 본다. 확인 칸이 있는 서류 종류(UploadPrecheckService.isTarget)여야 한다.
     */
    public List<ConfirmationField> fieldsOf(EvidenceVersion version) {
        return fields(version, jobs.findByRequestKey(precheckKey(version)).orElse(null));
    }

    private static List<ConfirmationField> fields(EvidenceVersion version, AiJob precheck) {
        List<FoundTransfer> found = precheck != null && precheck.getStatus() == JobStatus.DONE && precheck.getResultData() != null
                ? JSON.readValue(precheck.getResultData(), PrecheckVerdict.class).transfers() : List.of();
        return ConfirmationFields.of(DocumentType.valueOf(version.getEvidenceFile().getDocumentType()), version.getExtractedChunks(), found);
    }

    /** 고객이 확인한 값이 있으면 그 값, 없으면 읽은 값. 칸 key 체계가 같다. */
    private static Map<String, String> valuesOf(List<ConfirmationField> fields, CustomerConfirmation confirmation) {
        Map<String, String> values = new HashMap<>();
        if (confirmation == null) {
            fields.forEach(f -> values.put(f.key(), f.value()));
        } else {
            confirmation.fields().forEach(f -> values.put(f.key(), f.value()));
        }
        return values;
    }

    /**
     * 고객이 확인한 값으로 이름과 피해자 계좌 안내를 다시 만든다. PRECHECK 결과에 저장된 안내는 OCR 값 기준이라
     * 고객이 고쳐도 남기 때문이다. 점검 작업과 저장 결과는 건드리지 않는다.
     */
    private static List<PrecheckMessage> withConfirmedNotices(List<PrecheckMessage> stored, DocumentType type,
            CustomerConfirmation confirmation, CaseKnown known) {
        Map<String, String> values = valuesOf(List.of(), confirmation);
        PrecheckAppInput app = new PrecheckAppInput(known.victimName(), known.victimAccounts(), List.of());
        List<PrecheckMessage> notices = new ArrayList<>(stored.stream()
                .filter(n -> !PrecheckNotice.NAME_MISMATCH.name().equals(n.code())
                        && !PrecheckNotice.VICTIM_ACCOUNT_MISMATCH.name().equals(n.code())).toList());
        UploadPrecheckService.compareName(notices, type, values.get("name"), app);
        if (type == DocumentType.RELIEF_APPLICATION) {
            UploadPrecheckService.compareVictimAccount(notices, type, values.get("victimAccount"), app);
        }
        return notices;
    }

    private static boolean hasMismatchNotice(List<PrecheckMessage> notices) {
        return notices.stream().anyMatch(n -> MISMATCH_NOTICES.contains(n.code()));
    }

    /** 상태는 PASSED로 두어 확인 저장(UploadConfirmationService)이 계속 받아 고객이 값을 고칠 수 있게 하고, 넘어가는 것만 끈다. */
    private static Item withConfirmedMismatch(Item item) {
        List<PrecheckMessage> reasons = new ArrayList<>(item.reasons());
        reasons.add(new PrecheckMessage(PrecheckReason.CONFIRMED_MISMATCH.name(),
                "서류 내용이 고객님 정보나 고른 거래와 다릅니다. 거래를 다시 고르거나 서류 값을 고쳐 주세요."));
        return new Item(item.evidenceFileId(), item.evidenceVersionId(), item.documentType(), item.status(), false,
                reasons, item.notices(), item.fields(), item.confirmation());
    }

    /** 옛 결과에 저장된 거래 불일치 안내는 버리고 지금 비교한 결과로 맨 앞에 하나만 둔다. */
    private static List<PrecheckMessage> withTransactionNotice(List<PrecheckMessage> stored, boolean mismatch) {
        List<PrecheckMessage> notices = new ArrayList<>(stored.stream()
                .filter(n -> !PrecheckNotice.TRANSACTION_MISMATCH.name().equals(n.code())).toList());
        if (mismatch) {
            notices.addFirst(UploadPrecheckService.transactionMismatchNotice());
        }
        return notices;
    }

    static String readKey(EvidenceVersion version) {
        return JobKeys.readKey(version.getId());
    }

    static String precheckKey(EvidenceVersion version) {
        return JobKeys.precheckKey(version.getId(),
                JobKeys.precheckFingerprint(UploadPrecheckService.inputVersion(), version.getSha256()));
    }

    private static PrecheckVerdict verdict(EvidenceVersion version, AiJob read, AiJob precheck) {
        ExtractionStatus extraction = ExtractionStatus.valueOf(version.getExtractionStatus());
        return switch (extraction) {
            case PENDING -> AiJobService.READABLE_MIME_TYPES.contains(version.getMimeType())
                    ? new PrecheckVerdict(PrecheckStatus.CHECKING, List.of(), List.of())
                    : verdict(PrecheckStatus.BLOCKED, PrecheckReason.UNREADABLE,
                            "지원하지 않는 파일 형식입니다. PDF, PNG, JPG로 올려 주세요.");
            case FAILED -> read != null && (read.getStatus() == JobStatus.QUEUED || read.getStatus() == JobStatus.RUNNING)
                    ? new PrecheckVerdict(PrecheckStatus.CHECKING, List.of(), List.of())
                    : read != null && (JobError.EMPTY_TEXT.name().equals(read.getErrorCode())
                    || JobError.UNSUPPORTED_FILE.name().equals(read.getErrorCode()))
                    ? verdict(PrecheckStatus.BLOCKED, PrecheckReason.UNREADABLE,
                            "서류에서 글자를 읽지 못했습니다. 서류 전체가 밝게 보이도록 다시 찍어 올려 주세요.")
                    : PrecheckVerdict.unavailable();
            case DONE -> {
                if (precheck == null || precheck.getStatus() == JobStatus.QUEUED || precheck.getStatus() == JobStatus.RUNNING) {
                    yield new PrecheckVerdict(PrecheckStatus.CHECKING, List.of(), List.of());
                }
                yield precheck.getStatus() == JobStatus.FAILED ? PrecheckVerdict.unavailable()
                        : JSON.readValue(precheck.getResultData(), PrecheckVerdict.class);
            }
        };
    }

    private static PrecheckVerdict verdict(PrecheckStatus status, PrecheckReason reason, String message) {
        return new PrecheckVerdict(status, List.of(new PrecheckMessage(reason.name(), message)), List.of());
    }
}
