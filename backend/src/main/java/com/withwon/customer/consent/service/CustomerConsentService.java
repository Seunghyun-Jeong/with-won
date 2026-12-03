package com.withwon.customer.consent.service;

import com.withwon.customer.consent.controller.CreateConsentsRequest;
import com.withwon.customer.incident.controller.CustomerRequestInvalidException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.application.ApplicationConsent;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.application.ConsentType;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** CUS-08: 외부 AI 동의를 저장한다. 버전과 문구는 요청 값이 아니라 ConsentType(서버)의 것을 저장한다. */
@Service
public class CustomerConsentService {

    private final IncidentRepository incidentRepository;
    private final ApplicationConsentRepository consentRepository;
    private final Clock clock;

    @Autowired
    public CustomerConsentService(IncidentRepository incidentRepository,
                                  ApplicationConsentRepository consentRepository) {
        this(incidentRepository, consentRepository, Clock.systemUTC());
    }

    CustomerConsentService(IncidentRepository incidentRepository,
                           ApplicationConsentRepository consentRepository,
                           Clock clock) {
        this.incidentRepository = incidentRepository;
        this.consentRepository = consentRepository;
        this.clock = clock;
    }

    @Transactional
    public AgreedConsents agree(Long customerId, Long incidentId, CreateConsentsRequest request) {
        Incident incident = incidentRepository.findByIdAndCustomer_Id(incidentId, customerId)
                .orElseThrow(IncidentNotFoundException::new);
        validate(request);

        List<ApplicationConsent> consents = new ArrayList<>(
                consentRepository.findAllByIncident_IdOrderByAgreedAtDesc(incidentId));
        ConsentType type = ConsentType.EXTERNAL_AI;
        ApplicationConsent agreed = consents.stream()
                .filter(consent -> type.name().equals(consent.getConsentType()))
                .findFirst()
                .orElse(null);
        if (agreed == null) {
            agreed = consentRepository.save(new ApplicationConsent(incident, type.name(),
                    type.getPolicyVersion(), LocalDateTime.now(clock), type.getPolicyText()));
            consents.add(0, agreed);
        }
        return new AgreedConsents(incident, consents, agreed.getAgreedAt());
    }

    private void validate(CreateConsentsRequest request) {
        if (request.consents().isEmpty()
                || request.consents().stream().map(CreateConsentsRequest.ConsentItem::consentType)
                        .distinct().count() != request.consents().size()) {
            throw new CustomerRequestInvalidException("consents must contain each consentType once.");
        }
        for (CreateConsentsRequest.ConsentItem item : request.consents()) {
            if (!ConsentType.EXTERNAL_AI.name().equals(item.consentType())) {
                throw new CustomerRequestInvalidException("Only EXTERNAL_AI consent can be given here.");
            }
            if (!Boolean.TRUE.equals(item.agreed())) {
                throw new CustomerRequestInvalidException("agreed must be true.");
            }
            if (!ConsentType.EXTERNAL_AI.getPolicyVersion().equals(item.consentVersion())) {
                throw new CustomerRequestInvalidException("consentVersion is not the current version.");
            }
        }
    }

    public record AgreedConsents(Incident incident, List<ApplicationConsent> consents, LocalDateTime agreedAt) {
    }
}
