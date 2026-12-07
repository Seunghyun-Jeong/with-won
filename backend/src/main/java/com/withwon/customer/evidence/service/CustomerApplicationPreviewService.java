package com.withwon.customer.evidence.service;

import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.customer.CustomerRepository;
import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.withwon.integration.ai.service.PdfTextExtractor;
import com.withwon.integration.ai.service.ReadService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class CustomerApplicationPreviewService {
    private final IncidentRepository incidents;
    private final CustomerRepository customers;
    private final EvidenceFileRepository files;
    private final ApplicationConsentRepository consents;
    private final CustomerEvidenceAccessService access;
    private final ReadService reader;
    private final PdfTextExtractor pdfText;

    public CustomerApplicationPreviewService(IncidentRepository incidents, CustomerRepository customers, EvidenceFileRepository files,
            ApplicationConsentRepository consents, CustomerEvidenceAccessService access, ReadService reader,
            PdfTextExtractor pdfText) {
        this.incidents = incidents;
        this.customers = customers;
        this.files = files;
        this.consents = consents;
        this.access = access;
        this.reader = reader;
        this.pdfText = pdfText;
    }

    public record Preview(Relief relief, Police police, String recognizedAt, List<Transfer> compensationTransfers,
                          List<String> warnings) {}

    public Preview prepare(long customerId, long incidentId) {
        incidents.findByIdAndCustomer_Id(incidentId, customerId)
                .filter(item -> item.isDraft()).orElseThrow(IncidentNotFoundException::new);
        String customerName = customers.findById(customerId).orElseThrow(IncidentNotFoundException::new).getName();
        if (!consents.existsByIncident_IdAndConsentTypeAndPolicyVersion(incidentId, CustomerConsentPolicy.EXTERNAL_AI,
                CustomerConsentPolicy.EXTERNAL_AI_VERSION)) {
            throw new IllegalArgumentException("External document processing consent is required.");
        }
        var originals = files.findAllByIncident_IdAndIncident_Customer_IdOrderByCreatedAtDesc(incidentId, customerId);
        List<String> warnings = new ArrayList<>();
        var reliefFiles = originals.stream().filter(file -> is(file, DocumentType.RELIEF_APPLICATION))
                .map(file -> loadRelief(customerId, incidentId, file.getId())).flatMap(Optional::stream)
                .sorted(Comparator.comparing(file -> !"application/pdf".equals(file.version().getMimeType())))
                .toList();
        Relief relief = reliefFiles.stream().filter(file -> "application/pdf".equals(file.version().getMimeType()))
                .map(file -> readRelief(file, false)).flatMap(Optional::stream)
                .max(Comparator.comparingInt(item -> item.transfers().size())).orElseGet(() ->
                        reliefFiles.stream().limit(5).map(file -> readRelief(file, true))
                                .flatMap(Optional::stream).findFirst().orElse(null));
        Police police = originals.stream().filter(file -> is(file, DocumentType.INCIDENT_CONFIRMATION))
                .limit(5).map(file -> readPolice(customerId, incidentId, file)).flatMap(Optional::stream)
                .filter(item -> !item.reportNumber().isBlank() || !item.agency().isBlank() || !item.narrative().isBlank())
                .findFirst().orElse(null);
        if (police == null) warnings.add("사건사고사실확인원에서 읽지 못한 항목은 비워 두었어요.");
        if (relief == null) {
            warnings.add("거래와 신청인 정보가 보이는 피해구제신청서를 올려 주세요.");
            return new Preview(null, police, "", List.of(), warnings);
        }
        if (!compactName(relief.name()).equals(compactName(customerName))) {
            warnings.add("피해구제신청서에 표시된 신청인 성명을 확인해 주세요.");
            return new Preview(null, police, "", List.of(), warnings);
        }
        String policeNarrative = police == null ? "" : police.narrative();
        var unauthorized = ApplicationEvidenceExtractor.unauthorized(relief.transfers(), relief.narrative(), policeNarrative);
        if (unauthorized.isEmpty()) warnings.add("무단 이체임을 확인할 수 있는 거래 정보와 경위가 필요해요.");
        String recognizedAt = ApplicationEvidenceExtractor.recognizedAt(relief.narrative());
        if (recognizedAt.isBlank()) recognizedAt = ApplicationEvidenceExtractor.recognizedAt(policeNarrative);
        if (recognizedAt.isBlank()) warnings.add("최초 인지 일시는 서류에서 확인되지 않아 비워 두었어요.");
        return new Preview(relief, police, recognizedAt, unauthorized, warnings);
    }

    private Optional<CustomerEvidenceAccessService.DownloadedEvidence> loadRelief(long customerId, long incidentId, long fileId) {
        try {
            var stored = access.load(customerId, incidentId, fileId);
            return Objects.toString(stored.version().getOriginalName(), "").matches("피해구제신청서-[0-9a-f]{16}\\.pdf")
                    ? Optional.empty() : Optional.of(stored);
        } catch (EvidenceNotFoundException e) {
            return Optional.empty();
        }
    }

    private Optional<Relief> readRelief(CustomerEvidenceAccessService.DownloadedEvidence file, boolean allowOcr) {
        try {
            byte[] bytes = file.resource().getContentAsByteArray();
            var lines = allowOcr ? Optional.of(reader.read(bytes).lines()) : pdfText.extract(bytes);
            return lines.map(ApplicationEvidenceExtractor::relief)
                    .filter(relief -> !relief.name().isBlank() && !relief.transfers().isEmpty());
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private Optional<Police> readPolice(long customerId, long incidentId, EvidenceFile file) {
        try {
            var stored = access.load(customerId, incidentId, file.getId());
            return Optional.of(ApplicationEvidenceExtractor.police(reader.read(stored.resource().getContentAsByteArray()).lines()));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static boolean is(EvidenceFile file, DocumentType type) {
        return type.name().equals(file.getDocumentType());
    }

    private static String compactName(String name) {
        return name.replaceAll("\\s+", "");
    }
}
