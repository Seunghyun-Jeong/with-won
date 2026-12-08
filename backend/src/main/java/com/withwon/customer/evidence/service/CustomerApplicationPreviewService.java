package com.withwon.customer.evidence.service;

import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.customer.CustomerRepository;
import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.evidence.service.InvalidApplicationDocumentsException.Issue;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Transfer;
import com.withwon.integration.ai.service.ReadService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.core.io.Resource;
import org.springframework.util.ConcurrentLruCache;

@Service
public class CustomerApplicationPreviewService {
    public static final List<DocumentType> REQUIRED_DOCUMENTS = List.of(
            DocumentType.RELIEF_APPLICATION, DocumentType.INCIDENT_CONFIRMATION, DocumentType.ID_CARD);

    private final IncidentRepository incidents;
    private final CustomerRepository customers;
    private final EvidenceFileRepository files;
    private final ApplicationConsentRepository consents;
    private final CustomerEvidenceAccessService access;
    private final ConcurrentLruCache<StoredDocument, ApplicationDocumentCheck.Result> documentChecks;

    private record StoredDocument(DocumentType type, EvidenceVersion version, Resource resource) {
        @Override public boolean equals(Object other) {
            return other instanceof StoredDocument document && type == document.type
                    && version.getId().equals(document.version.getId());
        }

        @Override public int hashCode() {
            return Objects.hash(type, version.getId());
        }
    }

    public CustomerApplicationPreviewService(IncidentRepository incidents, CustomerRepository customers, EvidenceFileRepository files,
            ApplicationConsentRepository consents, CustomerEvidenceAccessService access, ReadService reader) {
        this.incidents = incidents;
        this.customers = customers;
        this.files = files;
        this.consents = consents;
        this.access = access;
        this.documentChecks = new ConcurrentLruCache<>(64, document -> {
            try {
                return ApplicationDocumentCheck.check(document.type(), reader.readLines(document.version(), document.resource()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    public record PolicePreview(String agency, String reportDate, String reportNumber, String narrative) {}

    public record Preview(Relief relief, PolicePreview police, String recognizedAt, List<Transfer> policeTransfers, List<Transfer> compensationTransfers,
                          List<String> warnings) {}

    public Preview prepare(long customerId, long incidentId) {
        var documents = inspect(customerId, incidentId);
        Relief relief = documents.relief();
        Police police = documents.police();
        List<String> warnings = new ArrayList<>();
        var policeTransfers = ApplicationEvidenceExtractor.policeTransfersFor(relief, police);
        var transfers = ApplicationEvidenceExtractor.mergeTransfers(relief.transfers(), policeTransfers);
        var unauthorized = ApplicationEvidenceExtractor.unauthorized(transfers, relief.narrative(), police.narrative());
        if (unauthorized.isEmpty()) warnings.add("무단 이체임을 확인할 수 있는 거래 정보와 경위가 필요해요.");
        String recognizedAt = ApplicationEvidenceExtractor.recognizedAt(relief.narrative());
        if (recognizedAt.isBlank()) recognizedAt = ApplicationEvidenceExtractor.recognizedAt(police.narrative());
        if (recognizedAt.isBlank()) warnings.add("최초 인지 일시는 서류에서 확인되지 않아 비워 두었어요.");
        return new Preview(relief, new PolicePreview(police.agency(), police.reportDate(), police.reportNumber(), police.narrative()),
                recognizedAt, policeTransfers, unauthorized, warnings);
    }

    public void requireValidDocuments(long customerId, long incidentId) {
        inspect(customerId, incidentId);
    }

    private record Documents(Relief relief, Police police) {}

    private Documents inspect(long customerId, long incidentId) {
        incidents.findByIdAndCustomer_Id(incidentId, customerId)
                .filter(item -> item.isDraft()).orElseThrow(IncidentNotFoundException::new);
        if (!consents.existsByIncident_IdAndConsentTypeAndPolicyVersion(incidentId, CustomerConsentPolicy.EXTERNAL_AI,
                CustomerConsentPolicy.EXTERNAL_AI_VERSION)) {
            throw new IllegalArgumentException("External document processing consent is required.");
        }
        String customerName = customers.findById(customerId).orElseThrow(IncidentNotFoundException::new).getName();
        var originals = files.findAllByIncident_IdAndIncident_Customer_IdOrderByCreatedAtDesc(incidentId, customerId);
        List<Issue> issues = new ArrayList<>();
        List<ApplicationDocumentCheck.Result> documents = new ArrayList<>();
        var reliefConfirmations = new ArrayList<CustomerConfirmation>();
        var policeConfirmations = new ArrayList<CustomerConfirmation>();
        for (DocumentType type : REQUIRED_DOCUMENTS) {
            int found = 0;
            for (EvidenceFile file : originals) {
                if (!type.name().equals(file.getDocumentType())) continue;
                found++;
                String fileName = null;
                try {
                    var stored = access.load(customerId, incidentId, file.getId());
                    fileName = stored.version().getOriginalName();
                    if (type == DocumentType.RELIEF_APPLICATION && isGeneratedRelief(fileName)) {
                        found--;
                        continue;
                    }
                    var result = documentChecks.get(new StoredDocument(type, stored.version(), stored.resource()));
                    if (result.code() != null) {
                        issues.add(new Issue(type, file.getId(), fileName, result.code(), result.message()));
                    } else if (result.relief() != null && !result.relief().name().isBlank()
                            && !compactName(result.relief().name()).equals(compactName(customerName))) {
                        issues.add(new Issue(type, file.getId(), fileName, "APPLICANT_MISMATCH", "피해구제신청서의 신청인 성명이 일치하지 않아요. 본인의 신청서를 올려 주세요."));
                    } else {
                        documents.add(result);
                        var confirmation = CustomerConfirmation.fromJson(stored.version().getCustomerConfirmation());
                        if (confirmation != null && type == DocumentType.RELIEF_APPLICATION) reliefConfirmations.add(confirmation);
                        if (confirmation != null && type == DocumentType.INCIDENT_CONFIRMATION) policeConfirmations.add(confirmation);
                    }
                } catch (EvidenceNotFoundException e) {
                    issues.add(new Issue(type, file.getId(), fileName, "UNREADABLE_DOCUMENT", "첨부 파일을 열 수 없어요. 파일을 다시 첨부해 주세요."));
                } catch (UncheckedIOException | IllegalArgumentException e) {
                    issues.add(new Issue(type, file.getId(), fileName, "UNREADABLE_DOCUMENT", "파일 내용을 읽을 수 없어요. 열 수 있는 PDF, JPG 또는 PNG를 다시 올려 주세요."));
                } catch (RuntimeException e) {
                    issues.add(new Issue(type, file.getId(), fileName, "READ_UNAVAILABLE", "서류 점검을 완료하지 못했어요. 잠시 후 다시 시도해 주세요."));
                }
            }
            if (found == 0) issues.add(new Issue(type, null, null, "MISSING_DOCUMENT", "필수 서류를 첨부해 주세요."));
        }
        if (!issues.isEmpty()) throw new InvalidApplicationDocumentsException(issues);
        Relief relief = ApplicationEvidenceExtractor.combineReliefPages(documents.stream()
                .map(ApplicationDocumentCheck.Result::relief).filter(Objects::nonNull).toList());
        Police police = documents.stream().map(ApplicationDocumentCheck.Result::police).filter(Objects::nonNull)
                .findFirst().orElseThrow();
        return new Documents(ConfirmedApplicationValues.relief(relief, police.singleTransfers(), reliefConfirmations),
                ConfirmedApplicationValues.police(police, policeConfirmations));
    }

    public static boolean isGeneratedRelief(String name) {
        return name != null && name.matches("피해구제신청서-[0-9a-f]{16}\\.pdf");
    }

    private static String compactName(String name) {
        return name.replaceAll("\\s+", "");
    }
}
