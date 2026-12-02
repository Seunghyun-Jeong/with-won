package com.withwon.employee.transaction.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentTransaction;
import com.withwon.domain.incident.IncidentTransactionRepository;
import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.employee.transaction.controller.ConfirmTransactionsRequest;
import com.withwon.employee.transaction.controller.ConfirmTransactionsResponse;
import com.withwon.employee.transaction.controller.ConfirmedTransactionResponse;
import com.withwon.employee.transaction.controller.TransactionAlreadyConfirmedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

// EMP-21: 담당 직원이 피해 거래를 확정한다. incident_transactions에 아직 없는 거래는 새로 만들고,
// 이미 후보로 올라와 있는 거래(직원-27 대조 결과 등)는 상태만 CONFIRMED로 바꾼다.
@Service
public class TransactionConfirmationService {

    private final EmployeeIncidentAccessService incidentAccess;
    private final IncidentTransactionRepository incidentTransactions;
    private final TransactionRepository transactions;
    private final EntityManager em;

    public TransactionConfirmationService(EmployeeIncidentAccessService incidentAccess,
                                          IncidentTransactionRepository incidentTransactions,
                                          TransactionRepository transactions,
                                          EntityManager em) {
        this.incidentAccess = incidentAccess;
        this.incidentTransactions = incidentTransactions;
        this.transactions = transactions;
        this.em = em;
    }

    @Transactional
    public ConfirmTransactionsResponse confirm(Long employeeId, Long incidentId, ConfirmTransactionsRequest request) {
        Incident incident = incidentAccess.getAssignedIncident(employeeId, incidentId);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        List<Long> transactionIds = List.copyOf(new LinkedHashSet<>(request.transactionIds()));
        List<OutgoingTransactionProjection> owned =
                transactions.findByIdsAndCustomer(transactionIds, incident.getCustomer().getId());
        if (owned.size() != transactionIds.size()) {
            throw new IllegalArgumentException(
                    "transactionIds must be outgoing transactions owned by the incident's customer.");
        }

        Map<Long, IncidentTransaction> existingByTransactionId = incidentTransactions
                .findAllByIncident_IdAndTransaction_IdIn(incidentId, transactionIds).stream()
                .collect(java.util.stream.Collectors.toMap(row -> row.getTransaction().getId(), Function.identity()));

        LocalDateTime now = LocalDateTime.now();
        for (Long transactionId : transactionIds) {
            IncidentTransaction row = existingByTransactionId.get(transactionId);
            if (row == null) {
                row = new IncidentTransaction(incident, transactions.getReferenceById(transactionId),
                        true, true, IncidentTransaction.STATUS_CONFIRMED);
            }
            row.confirm(request.reason(), employeeId, now);
            incidentTransactions.save(row);
        }
        try {
            incidentTransactions.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new TransactionAlreadyConfirmedException();
        }

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);

        List<OutgoingTransactionProjection> confirmed = transactions.findConfirmed(incidentId);
        BigDecimal confirmedDamageAmount = confirmed.stream()
                .map(OutgoingTransactionProjection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new ConfirmTransactionsResponse(
                confirmed.stream().map(ConfirmedTransactionResponse::from).toList(),
                confirmedDamageAmount,
                incident.getVersion());
    }
}
