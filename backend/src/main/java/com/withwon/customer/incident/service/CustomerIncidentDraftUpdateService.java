package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.UpdateIncidentDraftRequest;
import com.withwon.customer.incident.controller.ReliefApplicationFormRequest.RefundAssetAccount;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class CustomerIncidentDraftUpdateService {

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationFormVersionRepository applicationFormVersionRepository;
    private final IncidentTransactionRepository incidentTransactions;
    private final TransactionRepository transactions;
    private final ObjectMapper objectMapper;
    private final CustomerRefundAccountHistory refundAccountHistory;
    private final Clock clock;

    CustomerIncidentDraftUpdateService(IncidentRepository incidentRepository,
                                       ApplicationRepository applicationRepository,
                                       Clock clock) {
        this(incidentRepository, applicationRepository, null, null, null,
                new ObjectMapper().registerModule(new JavaTimeModule()), null, clock);
    }

    @Autowired
    public CustomerIncidentDraftUpdateService(IncidentRepository incidentRepository,
                                              ApplicationRepository applicationRepository,
                                              ApplicationFormVersionRepository applicationFormVersionRepository,
                                              IncidentTransactionRepository incidentTransactions,
                                              TransactionRepository transactions,
                                              ObjectMapper objectMapper,
                                              CustomerRefundAccountHistory refundAccountHistory) {
        this(incidentRepository, applicationRepository, applicationFormVersionRepository, incidentTransactions, transactions,
                objectMapper, refundAccountHistory, Clock.systemUTC());
    }

    private CustomerIncidentDraftUpdateService(IncidentRepository incidentRepository,
                                               ApplicationRepository applicationRepository,
                                               ApplicationFormVersionRepository applicationFormVersionRepository,
                                               IncidentTransactionRepository incidentTransactions,
                                               TransactionRepository transactions,
                                               ObjectMapper objectMapper,
                                               CustomerRefundAccountHistory refundAccountHistory,
                                               Clock clock) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.applicationFormVersionRepository = applicationFormVersionRepository;
        this.incidentTransactions = incidentTransactions;
        this.transactions = transactions;
        this.objectMapper = objectMapper;
        this.refundAccountHistory = refundAccountHistory;
        this.clock = clock;
    }

    @Transactional
    public UpdatedDraft update(Long customerId, Long incidentId, UpdateIncidentDraftRequest request) {
        var lookup = transactions == null ? incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                : incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId);
        Incident incident = lookup
                .orElseThrow(IncidentNotFoundException::new);
        if (!incident.isDraft() && ("CLOSED".equals(incident.getStatus()) || request.transactionIds() != null
                || request.applicationTypes() == null)) {
            throw new DraftUpdateNotAllowedException();
        }
        if (!request.version().equals(incident.getVersion())) {
            throw new IncidentVersionConflictException();
        }
        validateApplicationTypes(request.applicationTypes());
        RefundAssetAccount reusedRefundAccount = null;
        if (request.refundAccountSourceVersionId() != null) {
            if (request.reliefApplicationForm() == null || request.refundAccountSourceVersionId() < 1) {
                throw new IllegalArgumentException("A relief application form and a positive refund account source ID are required.");
            }
            reusedRefundAccount = refundAccountHistory.resolve(customerId, request.refundAccountSourceVersionId());
        }

        if (incident.isDraft() && request.incidentDescription() != null) {
            incident.updateDescription(request.incidentDescription());
        }

        List<Application> applications = applicationRepository
                .findAllByIncident_IdOrderByIdAsc(incidentId);
        if (request.applicationTypes() != null && transactions == null) {
            applicationRepository.deleteAllByIncident_Id(incidentId);
            applications = request.applicationTypes().stream()
                    .map(type -> new Application(incident, type, "DRAFT"))
                    .toList();
            applications = applicationRepository.saveAll(applications);
        } else if (request.applicationTypes() != null) {
            var current = new ArrayList<>(applications);
            applications = current;
            for (String type : request.applicationTypes()) {
                if (current.stream().noneMatch(application -> type.equals(application.getApplicationType()))) {
                    current.add(applicationRepository.save(new Application(incident, type, "DRAFT")));
                }
            }
        }
        if (request.transactionIds() != null) {
            saveTransactions(customerId, incident, applications, request);
        }
        var selected = transactions == null ? List.<OutgoingTransactionProjection>of()
                : transactions.findSelectedOutgoing(incidentId);
        boolean hasForm = request.reliefApplicationForm() != null || request.customerDraft() != null;
        if (hasForm) {
            var drafts = applications.stream().filter(application -> "DRAFT".equals(application.getStatus())).toList();
            saveFormVersions(incident, drafts, request, selected, reusedRefundAccount);
            if (incident.isDraft() && !drafts.isEmpty() && !Boolean.FALSE.equals(request.keepAsSavedDraft())) {
                incidentRepository.replaceSavedCustomerDraft(customerId, incidentId);
            }
        }
        var amount = selected.stream().map(OutgoingTransactionProjection::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        long version = incident.getVersion();
        if (transactions != null) {
            incidentRepository.flush();
            version = incident.getVersion();
            if (version == request.version()
                    && (hasForm || request.applicationTypes() != null || request.transactionIds() != null)) {
                incidentRepository.advanceCustomerVersion(incidentId);
                version++;
            }
        }
        return new UpdatedDraft(incident, applications, LocalDateTime.now(clock), selected.size(), amount, version);
    }

    private void saveTransactions(Long customerId, Incident incident, List<Application> applications,
                                  UpdateIncidentDraftRequest request) {
        var ids = request.transactionIds();
        var mode = request.transactionSelectionMode();
        if (mode != null && !Set.of("EVIDENCE_ONLY", "LEDGER").contains(mode)) {
            throw new IllegalArgumentException("Unsupported transaction selection mode.");
        }
        if (ids.stream().anyMatch(id -> id == null || id < 1) || new HashSet<>(ids).size() != ids.size()
                || ("EVIDENCE_ONLY".equals(request.transactionSelectionMode()) && !ids.isEmpty())) {
            throw new IllegalArgumentException("Invalid transaction selection.");
        }
        var ledger = ids.isEmpty() ? List.<OutgoingTransactionProjection>of() : transactions.findByIdsAndCustomer(ids, customerId);
        if (ledger.size() != ids.size()
                || (!ids.isEmpty() && incidentTransactions.existsByReservedTransactionIdInAndIncident_IdNot(ids, incident.getId()))) {
            throw new IllegalArgumentException("One or more transactions are unavailable.");
        }
        var compensationIds = request.compensationTransactionIds();
        validateCompensationTargets(request, ledger);
        var existing = incidentTransactions.findAllByIncident_IdOrderByIdAsc(incident.getId());
        var removed = existing.stream().filter(item -> !ids.contains(item.getTransaction().getId())).toList();
        if (removed.stream().anyMatch(item -> IncidentTransaction.STATUS_CONFIRMED.equals(item.getReviewStatus()))) {
            throw new IllegalArgumentException("Confirmed transactions cannot be removed.");
        }
        incidentTransactions.deleteAll(removed);
        boolean refund = applications.stream().anyMatch(app -> "REFUND".equals(app.getApplicationType()));
        boolean compensation = applications.stream().anyMatch(app -> "COMPENSATION".equals(app.getApplicationType()));
        var priorIds = existing.stream().map(item -> item.getTransaction().getId()).toList();
        if (compensationIds != null) {
            existing.stream().filter(item -> ids.contains(item.getTransaction().getId()))
                    .forEach(item -> item.updateDraftTargets(refund, compensation && compensationIds.contains(item.getTransaction().getId())));
        }
        incidentTransactions.saveAll(ids.stream().filter(id -> !priorIds.contains(id))
                .map(id -> new IncidentTransaction(incident, transactions.getReferenceById(id), refund,
                        compensation && (compensationIds == null || compensationIds.contains(id)), "PENDING"))
                .toList());
    }

    private void validateCompensationTargets(UpdateIncidentDraftRequest request, List<OutgoingTransactionProjection> ledger) {
        var ids = request.compensationTransactionIds();
        var form = request.compensationForm();
        if (ids == null && (form == null || form.evidenceTransfers() == null)) return;
        var evidence = form == null || form.evidenceTransfers() == null ? List.<Transfer>of()
                : form.evidenceTransfers();
        if (ids == null || ids.size() != evidence.size() || new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("Compensation transactions must match the evidence transfers.");
        }
        var transactionsById = ledger.stream().collect(Collectors.toMap(OutgoingTransactionProjection::getTransactionId, Function.identity()));
        for (int index = 0; index < ids.size(); index++) {
            var transaction = ids.get(index) == null ? null : transactionsById.get(ids.get(index));
            var transfer = evidence.get(index);
            if (transaction == null || transfer == null || transaction.getAmount().compareTo(BigDecimal.valueOf(transfer.amount())) != 0
                    || !transaction.getOccurredAt().truncatedTo(ChronoUnit.MINUTES).toString().equals(transfer.at())) {
                throw new IllegalArgumentException("Compensation evidence must identify a selected ledger transaction.");
            }
        }
    }

    private void saveFormVersions(Incident incident, List<Application> applications,
                                  UpdateIncidentDraftRequest request, List<OutgoingTransactionProjection> selected,
                                  RefundAssetAccount reusedRefundAccount) {
        var form = request.reliefApplicationForm();
        try {
            ObjectNode data = form == null ? objectMapper.createObjectNode() : objectMapper.valueToTree(form);
            if (reusedRefundAccount != null) {
                data.set("refundAssetAccount", objectMapper.valueToTree(reusedRefundAccount));
                data.put("refundAccountNumber", reusedRefundAccount.accountInfo());
            }
            var applicant = data.hasNonNull("applicant") ? (ObjectNode) data.get("applicant") : data.putObject("applicant");
            applicant.put("name", incident.getCustomer().getName());
            if (!applicant.hasNonNull("phone")) applicant.put("phone", incident.getCustomer().getPhone());
            if (request.transactionIds() != null && data.path("victimAccountTransfers").isArray()) {
                var records = data.withArray("victimAccountTransfers");
                for (int index = 0; index < request.transactionIds().size() && index < records.size(); index++) {
                    Long id = request.transactionIds().get(index);
                    if (records.get(index) instanceof ObjectNode record) {
                        selected.stream().filter(item -> id.equals(item.getTransactionId())).findFirst().ifPresent(item -> {
                            record.put("amount", item.getAmount());
                            record.put("transferredAt", item.getOccurredAt().toString());
                        });
                    }
                }
            }
            data.put("recipientFinancialCompany", "우리은행");
            data.put("transactionSelectionMode", request.transactionSelectionMode());
            if (request.customerDraft() != null) {
                var draft = objectMapper.valueToTree(request.customerDraft());
                if (draft.toString().length() > 100_000) {
                    throw new IllegalArgumentException("Invalid customer draft.");
                }
                data.set("customerDraft", draft);
            }
            var compensation = request.compensationForm();
            if (compensation != null) data.set("compensationForm", objectMapper.valueToTree(compensation));
            for (Application application : applications) {
                int nextVersion = applicationFormVersionRepository
                        .findTopByApplication_IdOrderByVersionNoDesc(application.getId())
                        .map(version -> version.getVersionNo() + 1)
                        .orElse(1);
                var versionData = data.deepCopy();
                String schema = "RELIEF_FORM_V1";
                if ("COMPENSATION".equals(application.getApplicationType()) && compensation != null) {
                    if (compensation.answers() != null) {
                        var codes = new HashSet<String>();
                        for (var answer : compensation.answers()) {
                            if (answer == null || answer.itemCode() == null || answer.answer() == null
                                    || !answer.itemCode().matches("(EX|FT)_[A-Z0-9_]+")
                                    || !Set.of("YES", "NO", "UNKNOWN", "NA").contains(answer.answer())
                                    || !codes.add(answer.itemCode())) throw new IllegalArgumentException("Invalid check item answer.");
                            versionData.put(answer.itemCode(), answer.answer());
                        }
                    }
                    if (compensation.schemaVersion() != null) schema = compensation.schemaVersion();
                }
                applicationFormVersionRepository.save(new ApplicationFormVersion(
                        application, nextVersion, "DRAFT", objectMapper.writeValueAsString(versionData), schema));
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not serialize relief application form.", e);
        }
    }

    private void validateApplicationTypes(List<String> applicationTypes) {
        if (applicationTypes == null) {
            return;
        }
        if (applicationTypes.isEmpty()
                || applicationTypes.stream().anyMatch(type -> type == null || type.isBlank())
                || new HashSet<>(applicationTypes).size() != applicationTypes.size()
                || !Set.of("REFUND", "COMPENSATION").containsAll(applicationTypes)) {
            throw new IllegalArgumentException("applicationTypes must contain unique non-blank values.");
        }
    }

    public record UpdatedDraft(Incident incident, List<Application> applications, LocalDateTime savedAt,
                               int selectedCount, BigDecimal selectedAmount, Long version) {
        public UpdatedDraft(Incident incident, List<Application> applications, LocalDateTime savedAt) {
            this(incident, applications, savedAt, 0, BigDecimal.ZERO, incident.getVersion());
        }
    }
}
