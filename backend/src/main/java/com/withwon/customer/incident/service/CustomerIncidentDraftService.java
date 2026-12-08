package com.withwon.customer.incident.service;

import com.withwon.customer.incident.controller.DraftDeletionNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CustomerIncidentDraftService {

    private static final String DRAFT_STATUS = "DRAFT";
    private static final Logger LOG = LoggerFactory.getLogger(CustomerIncidentDraftService.class);

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final JdbcTemplate jdbc;
    private final EvidenceStorage evidenceStorage;

    public CustomerIncidentDraftService(IncidentRepository incidentRepository,
                                        ApplicationRepository applicationRepository) {
        this(incidentRepository, applicationRepository, null, null);
    }

    @Autowired
    public CustomerIncidentDraftService(IncidentRepository incidentRepository,
                                        ApplicationRepository applicationRepository,
                                        JdbcTemplate jdbc, EvidenceStorage evidenceStorage) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.jdbc = jdbc;
        this.evidenceStorage = evidenceStorage;
    }

    @Transactional
    public void deleteDraft(Long customerId, Long incidentId) {
        var lookup = jdbc == null ? incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                : incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId);
        Incident incident = lookup
                .orElseThrow(IncidentNotFoundException::new);
        if (!DRAFT_STATUS.equals(incident.getStatus())) {
            throw new DraftDeletionNotAllowedException();
        }

        if (jdbc != null) {
            var evidenceKeys = jdbc.queryForList("""
                    SELECT ev.storage_key FROM evidence_versions ev
                    JOIN evidence_files ef ON ef.id = ev.evidence_file_id WHERE ef.incident_id = ?
                    UNION ALL
                    SELECT ev.masked_storage_key FROM evidence_versions ev
                    JOIN evidence_files ef ON ef.id = ev.evidence_file_id
                    WHERE ef.incident_id = ? AND ev.masked_storage_key IS NOT NULL
                    """, String.class, incidentId, incidentId);
            jdbc.update("DELETE FROM application_consents WHERE incident_id = ?", incidentId);
            jdbc.update("DELETE FROM incident_transactions WHERE incident_id = ?", incidentId);
            jdbc.update("DELETE FROM ai_jobs WHERE incident_id = ?", incidentId);
            jdbc.update("DELETE FROM application_form_versions WHERE application_id IN (SELECT id FROM applications WHERE incident_id = ?)", incidentId);
            jdbc.update("DELETE FROM evidence_versions WHERE evidence_file_id IN (SELECT id FROM evidence_files WHERE incident_id = ?)", incidentId);
            jdbc.update("DELETE FROM evidence_files WHERE incident_id = ?", incidentId);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    for (String key : evidenceKeys) {
                        try {
                            evidenceStorage.delete(key);
                        } catch (RuntimeException exception) {
                            LOG.warn("Storage cleanup failed for a deleted customer draft.", exception);
                        }
                    }
                }
            });
        }
        applicationRepository.deleteAllByIncident_Id(incidentId);
        incidentRepository.delete(incident);
    }
}
