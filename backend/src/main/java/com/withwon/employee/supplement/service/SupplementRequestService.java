package com.withwon.employee.supplement.service;

import com.withwon.customer.incident.controller.IncidentVersionConflictException;
import com.withwon.customer.intake.controller.IdempotencyConflictException;
import com.withwon.domain.application.Application;
import com.withwon.domain.application.ApplicationRepository;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.notification.Notification;
import com.withwon.domain.notification.NotificationRepository;
import com.withwon.domain.supplement.SupplementRequest;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.employee.supplement.controller.AffectedApplicationResponse;
import com.withwon.employee.supplement.controller.CreateSupplementRequestRequest;
import com.withwon.employee.supplement.controller.CreateSupplementRequestResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;

// EMP-23: 보완 요청 확정 및 발송. applicationIds 중 REFUND/COMPENSATION 타입이 있는지로
// refundTarget/compensationTarget을 정하고(그 트랙만 보완 대기로 전이), 알림을 같은 트랜잭션에서 저장한다.
@Service
public class SupplementRequestService {

    private static final long DEFAULT_DUE_DAYS = 14;
    private static final String STATUS_SENT = "SENT";

    private final EmployeeIncidentAccessService incidentAccess;
    private final ApplicationRepository applicationRepository;
    private final SupplementRequestRepository supplementRequestRepository;
    private final NotificationRepository notificationRepository;
    private final ObjectMapper objectMapper;
    private final EntityManager em;

    public SupplementRequestService(EmployeeIncidentAccessService incidentAccess,
                                    ApplicationRepository applicationRepository,
                                    SupplementRequestRepository supplementRequestRepository,
                                    NotificationRepository notificationRepository,
                                    ObjectMapper objectMapper,
                                    EntityManager em) {
        this.incidentAccess = incidentAccess;
        this.applicationRepository = applicationRepository;
        this.supplementRequestRepository = supplementRequestRepository;
        this.notificationRepository = notificationRepository;
        this.objectMapper = objectMapper;
        this.em = em;
    }

    @Transactional
    public CreateSupplementRequestResponse create(Long employeeId, Long incidentId,
                                                  CreateSupplementRequestRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key must not be blank.");
        }
        String requestHash = hashRequest(request);

        var existing = supplementRequestRepository.findByRequestKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!requestHash.equals(existing.get().getRequestHash())) {
                throw new IdempotencyConflictException();
            }
            return toResponse(existing.get(), request.applicationIds());
        }

        Incident incident = incidentAccess.getAssignedIncident(employeeId, incidentId);
        em.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
        if (!incident.getVersion().equals(request.version())) {
            throw new IncidentVersionConflictException();
        }

        List<Long> applicationIds = List.copyOf(new LinkedHashSet<>(request.applicationIds()));
        List<Application> applications = applicationRepository.findAllByIdInAndIncident_Id(applicationIds, incidentId);
        if (applications.size() != applicationIds.size()) {
            throw new IllegalArgumentException("applicationIds must belong to the incident.");
        }

        boolean refundTarget = applications.stream().anyMatch(app -> "REFUND".equals(app.getApplicationType()));
        boolean compensationTarget = applications.stream()
                .anyMatch(app -> "COMPENSATION".equals(app.getApplicationType()));
        LocalDateTime dueAt = request.dueDate() != null
                ? request.dueDate()
                : LocalDateTime.now().plusDays(DEFAULT_DUE_DAYS);
        String requiredItems = writeJson(request.requestedItems() == null ? List.of() : request.requestedItems());

        SupplementRequest supplementRequest = supplementRequestRepository.save(new SupplementRequest(
                incident, employeeId, refundTarget, compensationTarget, request.message(), requiredItems,
                STATUS_SENT, dueAt, LocalDateTime.now(), idempotencyKey, requestHash));

        applications.forEach(Application::markAwaitingSupplement);
        applicationRepository.saveAll(applications);

        notificationRepository.save(new Notification(
                incident.getCustomer().getId(), incident, null, "SUPPLEMENT_REQUEST",
                request.title(), request.message(), "SUPPLEMENT_REQUEST:" + supplementRequest.getId()));

        em.lock(incident, LockModeType.PESSIMISTIC_FORCE_INCREMENT);

        return new CreateSupplementRequestResponse(
                supplementRequest.getId(), supplementRequest.getStatus(),
                applications.stream().map(AffectedApplicationResponse::from).toList(),
                supplementRequest.getDueAt(), incident.getVersion());
    }

    private CreateSupplementRequestResponse toResponse(SupplementRequest supplementRequest, List<Long> applicationIds) {
        List<Application> applications = applicationRepository
                .findAllByIdInAndIncident_Id(applicationIds, supplementRequest.getIncidentId());
        return new CreateSupplementRequestResponse(
                supplementRequest.getId(), supplementRequest.getStatus(),
                applications.stream().map(AffectedApplicationResponse::from).toList(),
                supplementRequest.getDueAt(), supplementRequest.getIncidentVersion());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not serialize requestedItems.", exception);
        }
    }

    private String hashRequest(CreateSupplementRequestRequest request) {
        String value = request.applicationIds() + "\n" + request.title() + "\n" + request.message() + "\n"
                + request.requestedItems() + "\n" + request.dueDate() + "\n" + request.version();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(String.format("%02x", item));
            }
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
