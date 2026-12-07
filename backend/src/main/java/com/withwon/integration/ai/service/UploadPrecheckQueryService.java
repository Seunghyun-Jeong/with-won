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
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 업로드 서류 사전 점검 상태 조회(피해-27). 업로드 응답은 바로 주고 점검은 작업 큐가 하므로, 고객 화면이 이 조회를 다시 불러 상태를 본다.
 * 상태는 큐 상태에서 정한다. 표를 더하지 않고 PRECHECK 작업의 result_data를 읽는다. 서류에서 읽은 칸 값은 저장하지 않고
 * 조회할 때 extracted_chunks로 계산하고(ConfirmationFields), 고객이 확인한 값은 서류 버전의 customer_confirmation에서 읽는다.
 *
 * <p>동의 행이 없으면 모든 대상 서류가 NOT_CONSENTED다(READ가 만들어지지 않아 읽기 상태로는 알 수 없다). 읽기에서 글자가 없거나
 * 지원하지 않는 파일이면 BLOCKED(UNREADABLE)이다. 그 밖의 읽기 실패와 점검 작업 실패는 장애라 고객이 고칠 수 없어서 UNAVAILABLE이고,
 * 막지 않고 담당자가 확인한다. 내부 오류 내용은 고객에게 내보내지 않는다.
 * 읽기 실패나 점검이 끝나지 않은 서류도 값이 비어 있을 뿐 확인할 수 있어서, 고객이 직접 채워 확인하면 넘어갈 수 있다.
 */
@Service
public class UploadPrecheckQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final IncidentRepository incidents;
    private final ApplicationConsentRepository consents;
    private final AiEvidenceRepository evidences;
    private final AiJobRepository jobs;
    @Value("${withwon.ai.job-queue.enabled:false}")
    private boolean queueEnabled = true;
    @Value("${withwon.ai.customer-precheck.enabled:false}")
    private boolean customerPrecheckEnabled;

    public UploadPrecheckQueryService(IncidentRepository incidents, ApplicationConsentRepository consents,
            AiEvidenceRepository evidences, AiJobRepository jobs) {
        this.incidents = incidents;
        this.consents = consents;
        this.evidences = evidences;
        this.jobs = jobs;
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

        List<Item> items = new ArrayList<>();
        for (EvidenceVersion version : targets) {
            PrecheckVerdict verdict = consented ? verdict(version, jobByKey.get(readKey(version)), jobByKey.get(precheckKey(version)))
                    : verdict(PrecheckStatus.NOT_CONSENTED, PrecheckReason.NOT_CONSENTED,
                            "서류를 점검하려면 외부 AI 처리에 동의해 주세요.");
            boolean canRun = queueEnabled || (customerPrecheckEnabled && incident.isDraft()
                    && "CUSTOMER".equals(version.getEvidenceFile().getClassificationSource()));
            if (!canRun && verdict.status() == PrecheckStatus.CHECKING) {
                verdict = PrecheckVerdict.unavailable();
            }
            CustomerConfirmation confirmation = CustomerConfirmation.fromJson(version.getCustomerConfirmation());
            String documentType = version.getEvidenceFile().getDocumentType();
            items.add(new Item(version.getEvidenceFile().getId(), version.getId(), documentType, verdict.status(),
                    verdict.status().canProceed() && confirmation != null, verdict.reasons(), verdict.notices(),
                    ConfirmationFields.of(DocumentType.valueOf(documentType), version.getExtractedChunks()), confirmation));
        }
        boolean canProceed = CustomerApplicationPreviewService.REQUIRED_DOCUMENTS.stream()
                        .allMatch(type -> items.stream().anyMatch(item -> item.documentType().equals(type.name())))
                && items.stream().allMatch(Item::canProceed);
        return new UploadPrecheckReport(consented, canProceed, items);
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
