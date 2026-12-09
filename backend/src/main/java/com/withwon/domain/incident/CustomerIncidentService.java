package com.withwon.domain.incident;

import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ApplicationFormVersion;
import com.withwon.domain.application.ApplicationFormVersionRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.amendment.AmendmentRequest;
import com.withwon.domain.amendment.AmendmentRequestRepository;
import com.withwon.domain.refund.RefundResultRecord;
import com.withwon.domain.refund.RefundResultRecordRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class CustomerIncidentService {

    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationConsentRepository applicationConsentRepository;
    private final SupplementRequestRepository supplementRequestRepository;
    private final AmendmentRequestRepository amendmentRequestRepository;
    private final RefundResultRecordRepository refundResultRecordRepository;
    private final IncidentTransactionRepository incidentTransactionRepository;
    private final ApplicationFormVersionRepository applicationFormVersionRepository;

    public CustomerIncidentService(IncidentRepository incidentRepository,
                                   ApplicationRepository applicationRepository,
                                   ApplicationConsentRepository applicationConsentRepository,
                                   SupplementRequestRepository supplementRequestRepository,
                                   AmendmentRequestRepository amendmentRequestRepository,
                                   RefundResultRecordRepository refundResultRecordRepository,
                                   IncidentTransactionRepository incidentTransactionRepository,
                                   ApplicationFormVersionRepository applicationFormVersionRepository) {
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
        this.applicationConsentRepository = applicationConsentRepository;
        this.supplementRequestRepository = supplementRequestRepository;
        this.amendmentRequestRepository = amendmentRequestRepository;
        this.refundResultRecordRepository = refundResultRecordRepository;
        this.incidentTransactionRepository = incidentTransactionRepository;
        this.applicationFormVersionRepository = applicationFormVersionRepository;
    }

    public List<Incident> findCustomerIncidents(Long customerId) {
        requireCustomerId(customerId);
        return incidentRepository.findAllByCustomer_IdOrderByCreatedAtDescIdDesc(customerId);
    }

    public Optional<Incident> findCustomerIncident(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        return incidentRepository.findByIdAndCustomer_Id(incidentId, customerId);
    }

    public Optional<Incident> findLatestSavedDraft(Long customerId) {
        requireCustomerId(customerId);
        return incidentRepository.findSavedCustomerDraft(customerId);
    }

    public List<Application> findCustomerApplications(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return applicationRepository.findAllByIncident_IdOrderByIdAsc(incidentId);
    }

    public Map<Long, Map<String, String>> findCustomerApplicationStatuses(Long customerId, List<Long> incidentIds) {
        requireCustomerId(customerId);
        if (incidentIds.isEmpty()) return Map.of();
        return applicationRepository.findAllByIncident_Customer_IdAndIncident_IdInOrderByIdAsc(customerId, incidentIds)
                .stream().collect(Collectors.groupingBy(application -> application.getIncident().getId()))
                .entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                        entry -> customerApplicationStatuses(entry.getValue())));
    }

    // 고객에게도 실제 상태값만 보낸다. 금감원 제출 때 계좌별 모의 환급액이 먼저 저장되므로(DecisionService),
    // 환급액 등록 여부로 상태를 앞당기면 직원 웹보다 먼저 "환급금 확정"이 보인다.
    public Map<String, String> customerApplicationStatuses(List<Application> applications) {
        Map<String, String> statuses = new LinkedHashMap<>();
        for (Application application : applications) {
            statuses.put(application.getApplicationType(), application.getStatus());
        }
        return statuses;
    }

    public List<ApplicationConsent> findCustomerConsents(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return applicationConsentRepository.findAllByIncident_IdOrderByAgreedAtDesc(incidentId);
    }

    public List<SupplementRequest> findCustomerSupplementRequests(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return supplementRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(incidentId);
    }

    public List<AmendmentRequest> findCustomerAmendmentRequests(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return amendmentRequestRepository.findAllByIncident_IdOrderByCreatedAtDesc(incidentId);
    }

    public List<RefundResultRecord> findCustomerRefundResults(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return refundResultRecordRepository.findAllByIncident_IdOrderByVersionNoDesc(incidentId);
    }

    public List<IncidentTransaction> findCustomerIncidentTransactions(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return incidentTransactionRepository.findAllByIncident_IdOrderByIdAsc(incidentId);
    }

    public List<ApplicationFormVersion> findCustomerApplicationFormVersions(Long customerId, Long incidentId) {
        requireCustomerId(customerId);
        if (incidentId == null) {
            throw new IllegalArgumentException("incidentId must not be null.");
        }
        if (incidentRepository.findByIdAndCustomer_Id(incidentId, customerId).isEmpty()) {
            return List.of();
        }
        return applicationFormVersionRepository
                .findAllByApplication_Incident_IdOrderByApplication_IdAscVersionNoDesc(incidentId);
    }

    public Page<Incident> findCustomerIncidents(Long customerId, String status, Pageable pageable) {
        requireCustomerId(customerId);
        if (pageable == null) {
            throw new IllegalArgumentException("pageable must not be null.");
        }
        if (status == null || status.isBlank()) {
            return incidentRepository.findAllByCustomer_IdOrderByCreatedAtDescIdDesc(customerId, pageable);
        }
        return incidentRepository.findAllByCustomer_IdAndStatusOrderByCreatedAtDescIdDesc(
                customerId, status, pageable);
    }

    private void requireCustomerId(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("customerId must not be null.");
        }
    }
}
