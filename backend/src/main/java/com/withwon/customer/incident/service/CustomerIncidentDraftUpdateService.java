package com.withwon.customer.incident.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.customer.incident.controller.CompensationFormRequest;
import com.withwon.customer.incident.controller.CustomerRequestInvalidException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.ReliefApplicationFormRequest;
import com.withwon.customer.incident.controller.UpdateIncidentDraftRequest;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.transaction.controller.TransactionAlreadyConfirmedException;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItems;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CustomerIncidentDraftUpdateService {

    private static final String MODE_SELECTED_TRANSACTIONS = "SELECTED_TRANSACTIONS";
    private static final String MODE_EVIDENCE_ONLY = "EVIDENCE_ONLY";
    private static final String APPLICATION_TYPE_COMPENSATION = "COMPENSATION";
    private static final String COMPENSATION_FORM_KEY = "compensationForm";
    // 피해구제 신청서를 저장한 적 없는 신청에 자율배상 답만 먼저 저장할 때 쓰는 schema_version 기본값.
    // application_form_versions.schema_version이 VARCHAR(20)이라 20자를 넘기면 저장이 실패한다.
    private static final String RELIEF_SCHEMA_VERSION = "RELIEF_APP_V1";
    private static final Set<String> CHECK_ITEM_CODES = CheckItems.ALL.stream()
            .map(CheckItem::code).collect(Collectors.toSet());

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationFormVersionRepository applicationFormVersionRepository;
    private final IncidentTransactionRepository incidentTransactionRepository;
    private final TransactionRepository transactionRepository;
    private final CustomerApplicationProperties applicationProperties;
    private final ObjectMapper objectMapper;
    private final EntityManager em;
    private final Clock clock;

    @Autowired
    public CustomerIncidentDraftUpdateService(IncidentRepository incidentRepository,
                                              ApplicationRepository applicationRepository,
                                              ApplicationFormVersionRepository applicationFormVersionRepository,
                                              IncidentTransactionRepository incidentTransactionRepository,
                                              TransactionRepository transactionRepository,
                                              CustomerApplicationProperties applicationProperties,
                                              ObjectMapper objectMapper,
                                              EntityManager em) {
        this(incidentRepository, applicationRepository, applicationFormVersionRepository,
                incidentTransactionRepository, transactionRepository, applicationProperties,
                objectMapper, em, Clock.systemUTC());
    }

    CustomerIncidentDraftUpdateService(IncidentRepository incidentRepository,
                                       ApplicationRepository applicationRepository,
                                       ApplicationFormVersionRepository applicationFormVersionRepository,
                                       IncidentTransactionRepository incidentTransactionRepository,
                                       TransactionRepository transactionRepository,
                                       CustomerApplicationProperties applicationProperties,
                                       ObjectMapper objectMapper,
                                       EntityManager em,
                                       Clock clock) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.applicationFormVersionRepository = applicationFormVersionRepository;
        this.incidentTransactionRepository = incidentTransactionRepository;
        this.transactionRepository = transactionRepository;
        this.applicationProperties = applicationProperties;
        // 전역 ObjectMapper는 다른 코드도 쓰므로 건드리지 않고, form_data의 날짜만 ISO 문자열로 저장하게 복사본을 쓴다.
        this.objectMapper = objectMapper.copy().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.em = em;
        this.clock = clock;
    }

    @Transactional
    public UpdatedDraft update(Long customerId, Long incidentId, UpdateIncidentDraftRequest request) {
        Incident incident = incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                .orElseThrow(IncidentNotFoundException::new);
        if (!incident.isDraft()) {
            throw new DraftUpdateNotAllowedException();
        }
        if (!request.version().equals(incident.getVersion())) {
            throw new IncidentVersionConflictException();
        }
        validateApplicationTypes(request.applicationTypes());
        List<Long> selection = resolveTransactionSelection(
                request.transactionSelectionMode(), request.transactionIds());
        validateSelectableTransactions(customerId, incidentId, selection);

        List<Application> applications = applicationRepository
                .findAllByIncident_IdOrderByIdAsc(incidentId);
        if (request.compensationForm() != null) {
            List<String> types = request.applicationTypes() != null ? request.applicationTypes()
                    : applications.stream().map(Application::getApplicationType).toList();
            validateCompensationForm(request.compensationForm(), types);
        }

        boolean descriptionChanged = request.incidentDescription() != null;
        if (descriptionChanged) {
            incident.updateDescription(request.incidentDescription());
        }
        if (request.applicationTypes() != null) {
            applicationRepository.deleteAllByIncident_Id(incidentId);
            applications = request.applicationTypes().stream()
                    .map(type -> new Application(incident, type, "DRAFT"))
                    .toList();
            applications = applicationRepository.saveAll(applications);
        }
        boolean changed = selection != null && replaceSelectedTransactions(incident, selection);
        if (request.reliefApplicationForm() != null || request.compensationForm() != null) {
            changed |= saveFormVersions(incident, applications,
                    request.reliefApplicationForm(), request.compensationForm());
        }
        if (descriptionChanged) {
            // 설명이 바뀌면 사건 행이 바뀌어 version이 한 번 오른다. 여기서 미리 반영해 응답 version을 맞추고, 아래에서 또 올리지 않는다.
            incidentRepository.flush();
        } else if (changed) {
            em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }

        List<OutgoingTransactionProjection> selected = transactionRepository.findSelectedOutgoing(incidentId);
        long totalSelectedAmount = selected.stream()
                .map(OutgoingTransactionProjection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .longValueExact();
        return new UpdatedDraft(incident, applications, LocalDateTime.now(clock),
                selected.size(), totalSelectedAmount);
    }

    /** 요청이 정한 고른 거래 목록(중복 제거). 바꾸지 않는 요청이면 null. */
    private List<Long> resolveTransactionSelection(String mode, List<Long> transactionIds) {
        if (mode != null && !MODE_SELECTED_TRANSACTIONS.equals(mode) && !MODE_EVIDENCE_ONLY.equals(mode)) {
            throw new CustomerRequestInvalidException(
                    "transactionSelectionMode must be SELECTED_TRANSACTIONS or EVIDENCE_ONLY.");
        }
        if (MODE_EVIDENCE_ONLY.equals(mode)) {
            if (transactionIds != null && !transactionIds.isEmpty()) {
                throw new CustomerRequestInvalidException("transactionIds must be empty for EVIDENCE_ONLY.");
            }
            return List.of();
        }
        if (transactionIds == null) {
            return null;
        }
        if (transactionIds.stream().anyMatch(Objects::isNull)) {
            throw new CustomerRequestInvalidException("transactionIds must not contain null.");
        }
        return transactionIds.stream().distinct().toList();
    }

    private void validateSelectableTransactions(Long customerId, Long incidentId, List<Long> selection) {
        if (selection == null || selection.isEmpty()) {
            return;
        }
        if (transactionRepository.findByIdsAndCustomer(selection, customerId).size() != selection.size()) {
            throw new CustomerRequestInvalidException(
                    "transactionIds must be outgoing transactions owned by the customer.");
        }
        if (incidentTransactionRepository.existsByReservedTransactionIdInAndIncident_IdNot(selection, incidentId)) {
            throw new TransactionAlreadyConfirmedException();
        }
    }

    // 고른(SELECTED) 행만 바꾼다. 담당자가 확정(CONFIRMED)하거나 제외(REJECTED)한 거래는 목록에 와도 그대로 둔다.
    private boolean replaceSelectedTransactions(Incident incident, List<Long> selection) {
        List<IncidentTransaction> rows = incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(incident.getId());
        List<IncidentTransaction> removed = rows.stream()
                .filter(row -> IncidentTransaction.STATUS_SELECTED.equals(row.getReviewStatus()))
                .filter(row -> !selection.contains(row.getTransaction().getId()))
                .toList();
        Set<Long> existing = rows.stream().map(row -> row.getTransaction().getId()).collect(Collectors.toSet());
        List<IncidentTransaction> added = selection.stream()
                .filter(transactionId -> !existing.contains(transactionId))
                .map(transactionId -> new IncidentTransaction(incident,
                        transactionRepository.getReferenceById(transactionId),
                        true, true, IncidentTransaction.STATUS_SELECTED))
                .toList();
        incidentTransactionRepository.deleteAll(removed);
        incidentTransactionRepository.saveAll(added);
        return !removed.isEmpty() || !added.isEmpty();
    }

    private void validateCompensationForm(CompensationFormRequest form, List<String> applicationTypes) {
        if (!form.schemaVersion().equals(applicationProperties.getSchemaVersion())) {
            throw new CustomerRequestInvalidException("Unsupported schemaVersion.");
        }
        if (!applicationTypes.contains(APPLICATION_TYPE_COMPENSATION)) {
            throw new CustomerRequestInvalidException("compensationForm requires a COMPENSATION application.");
        }
        Set<String> answered = new HashSet<>();
        for (CompensationFormRequest.AnswerEntry entry : form.answers()) {
            if (!CHECK_ITEM_CODES.contains(entry.itemCode())) {
                throw new CustomerRequestInvalidException("Unknown itemCode: " + entry.itemCode());
            }
            if (!answered.add(entry.itemCode())) {
                throw new CustomerRequestInvalidException("Duplicate itemCode: " + entry.itemCode());
            }
            if (Arrays.stream(CheckItem.Answer.values()).noneMatch(answer -> answer.name().equals(entry.answer()))) {
                throw new CustomerRequestInvalidException("answer must be YES, NO, UNKNOWN or NA.");
            }
        }
    }

    // 피해구제 신청서는 신청 전체에, 자율배상 답은 자율배상 신청에만 쓴다. 같은 요청이면 버전 하나로 합친다.
    private boolean saveFormVersions(Incident incident, List<Application> applications,
                                  ReliefApplicationFormRequest relief, CompensationFormRequest compensation) {
        ObjectNode reliefData = relief == null ? null : objectMapper.valueToTree(toSavedForm(incident, relief));
        JsonNode compensationData = compensation == null ? null : objectMapper.valueToTree(compensation);
        boolean saved = false;
        for (Application application : applications) {
            boolean compensationApplication = APPLICATION_TYPE_COMPENSATION.equals(application.getApplicationType());
            boolean writesCompensation = compensation != null && compensationApplication;
            if (relief == null && !writesCompensation) {
                continue;
            }
            Optional<ApplicationFormVersion> top = applicationFormVersionRepository
                    .findTopByApplication_IdOrderByVersionNoDesc(application.getId());
            ObjectNode topData = top.map(version -> parseFormData(version.getFormData()))
                    .orElseGet(objectMapper::createObjectNode);
            ObjectNode formData = relief != null ? reliefData.deepCopy() : topData;
            if (writesCompensation) {
                formData.set(COMPENSATION_FORM_KEY, compensationData);
            } else if (topData.has(COMPENSATION_FORM_KEY)) {
                // 피해구제 신청서를 다시 저장해도 이미 저장한 자율배상 답이 사라지지 않게 옮겨 담는다.
                formData.set(COMPENSATION_FORM_KEY, topData.get(COMPENSATION_FORM_KEY));
            }
            applicationFormVersionRepository.save(new ApplicationFormVersion(
                    application, top.map(version -> version.getVersionNo() + 1).orElse(1), "DRAFT",
                    toJson(formData), top.map(ApplicationFormVersion::getSchemaVersion).orElse(RELIEF_SCHEMA_VERSION)));
            saved = true;
        }
        return saved;
    }

    private SavedReliefApplicationForm toSavedForm(Incident incident, ReliefApplicationFormRequest form) {
        var applicant = form.applicant();
        var customer = incident.getCustomer();
        return new SavedReliefApplicationForm(
                new SavedApplicant(
                        applicant != null && applicant.name() != null ? applicant.name() : customer.getName(),
                        applicant == null ? null : applicant.birthDate(),
                        applicant == null ? null : applicant.address(),
                        applicant != null && applicant.phone() != null ? applicant.phone() : customer.getPhone(),
                        applicant == null ? null : applicant.email()),
                form.victimAccountTransfers(), form.fraudAccountDeposits(), form.refundAssetAccount(),
                form.applicationReason(), form.refundAccountNumber(), "우리은행",
                null, null, null);
    }

    private ObjectNode parseFormData(String formData) {
        try {
            if (objectMapper.readTree(formData) instanceof ObjectNode node) {
                return node;
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored form_data is not valid JSON.", e);
        }
        throw new IllegalStateException("Stored form_data is not a JSON object.");
    }

    private String toJson(JsonNode formData) {
        try {
            return objectMapper.writeValueAsString(formData);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not serialize application form.", e);
        }
    }

    private record SavedReliefApplicationForm(
            SavedApplicant applicant,
            Object victimAccountTransfers,
            Object fraudAccountDeposits,
            Object refundAssetAccount,
            String applicationReason,
            String refundAccountNumber,
            String recipientFinancialCompany,
            String receiptNumber,
            String receiptDate,
            String applicationDate
    ) {
    }

    private record SavedApplicant(String name, String birthDate, String address,
                                  String phone, String email) {
    }

    private void validateApplicationTypes(List<String> applicationTypes) {
        if (applicationTypes == null) {
            return;
        }
        if (applicationTypes.isEmpty()
                || applicationTypes.stream().anyMatch(type -> type == null || type.isBlank())
                || new HashSet<>(applicationTypes).size() != applicationTypes.size()) {
            throw new IllegalArgumentException("applicationTypes must contain unique non-blank values.");
        }
    }

    public record UpdatedDraft(Incident incident, List<Application> applications, LocalDateTime savedAt,
                               int selectedTransactionCount, long totalSelectedAmount) {
    }
}
