package com.withwon.customer.intake.service;

import com.withwon.customer.intake.controller.CreateIncidentRequest;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.customer.CustomerRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;

@Service
public class CustomerIncidentIntakeService {

    private static final String DRAFT_STATUS = "DRAFT";

    private final CustomerRepository customerRepository;
    private final IncidentRepository incidentRepository;
    private final ApplicationRepository applicationRepository;

    public CustomerIncidentIntakeService(CustomerRepository customerRepository,
                                         IncidentRepository incidentRepository,
                                         ApplicationRepository applicationRepository) {
        this.customerRepository = customerRepository;
        this.incidentRepository = incidentRepository;
        this.applicationRepository = applicationRepository;
    }

    @Transactional
    public CreatedIncident create(Long customerId, CreateIncidentRequest request, String idempotencyKey) {
        if (customerId == null) {
            throw new IllegalArgumentException("customerId must not be null.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        validateApplicationTypes(request);

        String requestHash = hashRequest(request.applicationTypes());
        var existing = incidentRepository.findByCustomer_IdAndSubmitKey(customerId, idempotencyKey);
        if (existing.isPresent()) {
            Incident incident = existing.get();
            if (!requestHash.equals(incident.getSubmitRequestHash())) {
                throw new IdempotencyConflictException();
            }
            return new CreatedIncident(incident,
                    applicationRepository.findAllByIncident_IdOrderByIdAsc(incident.getId()));
        }

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(EntityNotFoundException::new);
        // 최댓값 + 1 방식이라 두 요청이 같은 번호를 읽으면 UNIQUE 제약으로 한쪽이 롤백된다.
        // 시연 규모라 동시 생성이 드물어 재시도는 두지 않았고, 같은 Idempotency-Key로 다시 보내면 새 번호를 받는다.
        // 가장 큰 번호의 초안을 지우면 그 번호가 다시 쓰일 수 있다.
        Long maxNumber = incidentRepository.findMaxPcNumber();
        String incidentNumber = Incident.numberOf((maxNumber == null ? 0 : maxNumber) + 1);
        Incident incident = new Incident(customer, incidentNumber, DRAFT_STATUS, null);
        incident.setSubmitRequest(idempotencyKey, requestHash);
        Incident savedIncident = incidentRepository.save(incident);

        List<Application> applications = request.applicationTypes().stream()
                .map(type -> new Application(savedIncident, type, DRAFT_STATUS))
                .toList();
        applications = applicationRepository.saveAll(applications);
        return new CreatedIncident(savedIncident, applications);
    }

    private void validateApplicationTypes(CreateIncidentRequest request) {
        if (request == null || request.applicationTypes() == null || request.applicationTypes().isEmpty()) {
            throw new IllegalArgumentException("applicationTypes must not be empty.");
        }
        if (new HashSet<>(request.applicationTypes()).size() != request.applicationTypes().size()) {
            throw new IllegalArgumentException("applicationTypes must not contain duplicates.");
        }
    }

    private String hashRequest(List<String> applicationTypes) {
        String canonical = applicationTypes.stream().sorted().reduce((left, right) -> left + "\n" + right)
                .orElseThrow();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(String.format("%02x", item));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    public record CreatedIncident(Incident incident, List<Application> applications) {
    }
}
