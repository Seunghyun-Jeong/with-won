package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.evidence.controller.UploadConfirmationConflictException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.ConfirmationRequest;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객이 서류에서 읽은 값을 확인하고 고쳐서 저장한다(피해-27). 저장은 고객이 확인한 값과 칸마다 "고객이 수정함"(edited) 표시뿐이다.
 * OCR 원래 값은 따로 저장하지 않는다(extracted_chunks에 있다). edited는 서버가 정한다. 확인 시점에 뽑은 OCR 값과 공백 차이를 무시하고
 * 다르면 true이고, OCR 값이 없었는데 고객이 채운 칸도 true다. 고객이 고친 값은 진술이고 증거는 서류 원본이라 AI 분석 입력은 바꾸지 않는다.
 *
 * <p>점검이 막는 서류(PrecheckStatus.canProceed가 false: 다른 서류나 글자 없음, 외부 AI 동의 없음)는 확인을 거절한다. 읽는 중(CHECKING)이거나
 * 점검 불가(UNAVAILABLE, 읽기 실패 포함)인 서류는 받는다. 점검이 멈춰도 고객이 직접 입력해 넘어가게 하려는 것이다. 확인한 뒤 점검이 다른 서류로 끝나면 BLOCKED가 이긴다
 * (서류별 canProceed가 점검 상태와 확인을 함께 본다). 서류를 다시 올리면 새 버전이라 확인이 자연히 초기화된다.
 */
@Service
public class UploadConfirmationService {

    private final IncidentRepository incidents;
    private final AiEvidenceRepository evidences;
    private final UploadPrecheckQueryService query;

    public UploadConfirmationService(IncidentRepository incidents, AiEvidenceRepository evidences, UploadPrecheckQueryService query) {
        this.incidents = incidents;
        this.evidences = evidences;
        this.query = query;
    }

    /**
     * 서류 파일의 최신 버전을 확인한다. 본인 사건이 아니면 IncidentNotFoundException(404), 서류 파일이 사건에 없으면 EvidenceNotFoundException(404),
     * 임시저장(DRAFT)이 아니면 DraftUpdateNotAllowedException(409), 서류 버전이 최신이 아니거나 확인을 받을 수 없는 상태면
     * UploadConfirmationConflictException(409), 필수 칸이 비었거나 모르는 key면 IllegalArgumentException(400)이다. 확인 뒤의 조회 결과를 돌려준다.
     */
    @Transactional
    public UploadPrecheckReport confirm(long customerId, long incidentId, long evidenceFileId, ConfirmationRequest request) {
        if (request == null || request.evidenceVersionId() == null || request.values() == null) {
            throw new IllegalArgumentException("evidenceVersionId and values are required.");
        }
        var incident = incidents.findByIdAndCustomer_Id(incidentId, customerId).orElseThrow(IncidentNotFoundException::new);
        if (!incident.isDraft()) {
            throw new DraftUpdateNotAllowedException();
        }
        EvidenceVersion version = evidences.findLatestVersions(incidentId).stream()
                .filter(v -> v.getEvidenceFile().getId().equals(evidenceFileId)).findFirst()
                .orElseThrow(EvidenceNotFoundException::new);
        if (!UploadPrecheckService.isTarget(version)) {
            throw new IllegalArgumentException("Document does not need confirmation: " + evidenceFileId);
        }
        if (!version.getId().equals(request.evidenceVersionId())) {
            throw new UploadConfirmationConflictException(UploadConfirmationConflictException.STALE_VERSION,
                    "Evidence version is not the latest.");
        }
        Item item = query.read(customerId, incidentId).evidences().stream()
                .filter(i -> i.evidenceFileId().equals(evidenceFileId)).findFirst().orElseThrow(EvidenceNotFoundException::new);
        if (!item.status().canProceed()) {
            throw new UploadConfirmationConflictException(UploadConfirmationConflictException.NOT_ALLOWED,
                    "Document cannot be confirmed in status " + item.status());
        }

        Set<String> keys = item.fields().stream().map(ConfirmationField::key).collect(Collectors.toSet());
        if (!keys.containsAll(request.values().keySet())) {
            throw new IllegalArgumentException("Unknown confirmation field key.");
        }
        List<CustomerConfirmation.Field> confirmed = item.fields().stream().map(f -> {
            String value = blankToNull(request.values().get(f.key()));
            if (f.required() && value == null) {
                throw new IllegalArgumentException("Required confirmation field is empty: " + f.key());
            }
            return new CustomerConfirmation.Field(f.key(), f.label(), value, !compact(f.value()).equals(compact(value)));
        }).toList();
        version.confirmByCustomer(new CustomerConfirmation(LocalDateTime.now(), confirmed).toJson());
        return query.read(customerId, incidentId);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** 공백 차이를 무시하고 비교하려고 공백을 모두 뗀다. 값이 없으면 빈 글이다. */
    private static String compact(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }
}
