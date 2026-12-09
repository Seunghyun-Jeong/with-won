package com.withwon.employee.review.service;

import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.review.controller.ReviewDataResponse;
import com.withwon.employee.transaction.controller.ConfirmedTransactionResponse;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.service.AnalysisQueryService;
import com.withwon.integration.ai.service.AnalysisQueryService.Classified;
import com.withwon.integration.ai.service.AnalysisQueryService.DocChecked;
import com.withwon.integration.ai.service.PersonalInfoMask;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import com.withwon.integration.ai.service.UploadPrecheckService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검수 화면 자료 조회(명세 EMP-11)의 서류 구역. 담당자 확인 뒤 사건의 서류 파일마다 최신 버전과, 그 버전의 가장 최근 AI 분류 제안(직원-5)과 AI 서류 점검 결과(직원-24)를 준다.
 * 거래 구역(TRANSACTION)은 사건 고객의 출금 거래 후보와 확정된 거래를 준다.
 * 직원-27 대조(matches)는 입력(ClaimedTransfer)이 없어, 기간 필터와 페이징은 모의 원장이라 고객당 거래가 몇 건뿐이어서 넣지 않았다.
 */
@Service
public class ReviewDataService {

    public static final String SECTION_EVIDENCE = "EVIDENCE";
    public static final String SECTION_TRANSACTION = "TRANSACTION";

    private final EmployeeIncidentAccessService access;
    private final AiEvidenceRepository evidences;
    private final AnalysisQueryService queries;
    private final TransactionRepository transactions;
    private final UploadPrecheckQueryService precheckQueries;

    public ReviewDataService(EmployeeIncidentAccessService access, AiEvidenceRepository evidences, AnalysisQueryService queries,
                             TransactionRepository transactions, UploadPrecheckQueryService precheckQueries) {
        this.access = access;
        this.evidences = evidences;
        this.queries = queries;
        this.transactions = transactions;
        this.precheckQueries = precheckQueries;
    }

    @Transactional(readOnly = true)
    public ReviewDataResponse get(Long employeeId, Long incidentId, String section) {
        Incident incident = access.getViewableIncident(employeeId, incidentId);
        if (SECTION_TRANSACTION.equals(section)) {
            return transactionSection(incident, incidentId);
        }
        if (!SECTION_EVIDENCE.equals(section)) {
            throw new ReviewRequestInvalidException("지원하지 않는 section입니다: " + section
                    + " (가능한 값: " + SECTION_EVIDENCE + ", " + SECTION_TRANSACTION + ")");
        }
        List<EvidenceVersion> latest = evidences.findLatestVersions(incidentId);
        Map<Long, Classified> classified = queries.classifications(incidentId);
        return new ReviewDataResponse(
                latest.stream().map(v -> new ReviewDataResponse.EvidenceFileItem(v.getEvidenceFile().getId(),
                        v.getEvidenceFile().getDocumentType(), v.getEvidenceFile().getClassificationSource(), v.getId(),
                        v.getOriginalName(), v.getMimeType(), customerConfirmation(v))).toList(),
                latest.stream().filter(v -> classified.containsKey(v.getId())).map(v -> {
                    Classified c = classified.get(v.getId());
                    return new ReviewDataResponse.Classification(v.getEvidenceFile().getId(), v.getId(), c.version().getId(),
                            c.suggestion().documentType(), PersonalInfoMask.mask(c.suggestion().reason()), c.suggestion().status(),
                            PersonalInfoMask.maskJson(c.suggestion().evidence()), EvidenceFile.CLASSIFICATION_SOURCE_EMPLOYEE
                                    .equals(v.getEvidenceFile().getClassificationSource()));
                }).toList(),
                documentChecks(incidentId, latest), List.of(), List.of(), null);
    }

    /**
     * 고객이 확인한 값에 서류 원본에서 읽은 값(ocrValue)을 붙인다. OCR 값은 저장하지 않고 extracted_chunks로 다시 계산한다.
     * 확인한 뒤 담당자가 종류를 확인 대상이 아닌 것으로 고쳤으면 계산할 칸이 없어 ocrValue는 null이다.
     */
    private ReviewDataResponse.CustomerConfirmation customerConfirmation(EvidenceVersion version) {
        CustomerConfirmation confirmation = CustomerConfirmation.fromJson(version.getCustomerConfirmation());
        if (confirmation == null) {
            return null;
        }
        String type = version.getEvidenceFile().getDocumentType();
        Map<String, String> ocr = new HashMap<>();
        if (UploadPrecheckService.isTarget(type)) {
            precheckQueries.fieldsOf(version).forEach(f -> ocr.put(f.key(), f.value()));
        }
        return new ReviewDataResponse.CustomerConfirmation(confirmation.confirmedAt(), confirmation.fields().stream()
                .map(f -> new ReviewDataResponse.ConfirmedField(f.key(), f.label(), PersonalInfoMask.mask(f.value()), f.edited(),
                        PersonalInfoMask.mask(ocr.get(f.key())))).toList());
    }

    private ReviewDataResponse transactionSection(Incident incident, Long incidentId) {
        List<ReviewDataResponse.AvailableTransaction> available = transactions
                .findReviewCandidates(incident.getCustomer().getId(), incidentId).stream()
                .map(r -> new ReviewDataResponse.AvailableTransaction(r.getTransactionId(), r.getAmount(), r.getOccurredAt(),
                        r.getCounterpartyBank(), r.getCounterpartyAccount(), r.getReviewStatus(),
                        r.getReservedByOtherIncident().intValue() == 1))
                .toList();
        List<OutgoingTransactionProjection> confirmed = transactions.findConfirmed(incidentId);
        BigDecimal confirmedDamageAmount = confirmed.stream().map(OutgoingTransactionProjection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReviewDataResponse(List.of(), List.of(), List.of(), available,
                confirmed.stream().map(ConfirmedTransactionResponse::from).toList(), confirmedDamageAmount);
    }

    /**
     * 점검한 서류 버전이 그 서류 파일의 최신이 아니면 outdated로 남긴다(옛 버전 결과를 빼면 AI 결과가 없는 것과 같아진다).
     * 서류 버전이 사건의 서류에 없으면 저장 자료가 어긋난 것이라 예외다.
     */
    private List<ReviewDataResponse.DocumentCheckItem> documentChecks(Long incidentId, List<EvidenceVersion> latest) {
        DocChecked checked = queries.docChecks(incidentId).orElse(null);
        if (checked == null) {
            return List.of();
        }
        Map<Long, Long> fileIdByVersion = new HashMap<>();
        evidences.findAllVersions(incidentId).forEach(v -> fileIdByVersion.put(v.getId(), v.getEvidenceFile().getId()));
        Map<Long, Long> latestVersionByFile = new HashMap<>();
        latest.forEach(v -> latestVersionByFile.put(v.getEvidenceFile().getId(), v.getId()));
        return checked.documents().stream().map(d -> {
            Long fileId = fileIdByVersion.get(d.evidenceVersionId());
            if (fileId == null) {
                throw new IllegalStateException("서류 점검 결과의 서류 버전이 사건에 없다: " + d.evidenceVersionId());
            }
            boolean outdated = !checked.latestJob() || latestVersionByFile.get(fileId) != d.evidenceVersionId();
            return new ReviewDataResponse.DocumentCheckItem(fileId, d.evidenceVersionId(), checked.version().getId(), d.needsSupplement(),
                    d.issues().stream().map(i -> new ReviewDataResponse.DocumentIssue(PersonalInfoMask.mask(i.text()), i.status(),
                            PersonalInfoMask.maskJson(i.evidence()))).toList(),
                    outdated);
        }).toList();
    }
}
