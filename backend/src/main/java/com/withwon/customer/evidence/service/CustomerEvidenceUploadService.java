package com.withwon.customer.evidence.service;

import com.withwon.customer.evidence.controller.AdditionalEvidenceNotAllowedException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.customer.application.config.CustomerConsentPolicy;
import com.withwon.domain.application.ApplicationConsentRepository;
import com.withwon.domain.supplement.SupplementRequestRepository;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.IncidentRepository;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class CustomerEvidenceUploadService {

    private static final long MAX_IMAGE_SIZE = 10 * 1024 * 1024;
    private static final long MAX_DOCUMENT_SIZE = 20 * 1024 * 1024;
    private static final long MAX_AUDIO_SIZE = 50 * 1024 * 1024;
    private static final long MAX_BATCH_SIZE = 200 * 1024 * 1024;
    private static final Set<String> ADDITIONAL_DOCUMENT_TYPES = Set.of(
            DocumentType.EVIDENCE.name(), DocumentType.TRANSFER_HISTORY.name(), DocumentType.PHOTO.name(),
            DocumentType.CALL_RECORDING.name(), DocumentType.TRANSCRIPT.name());
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/gif",
            "image/png",
            "image/webp",
            "image/bmp",
            "image/tiff",
            "audio/mpeg",
            "audio/mp4",
            "audio/wav",
            "audio/x-wav",
            "audio/ogg",
            "audio/webm",
            "text/plain",
            "text/csv",
            "application/rtf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/x-hwp",
            "application/haansofthwp",
            "application/octet-stream");

    private static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            "exe", "dll", "com", "bat", "cmd", "ps1", "sh", "msi", "scr", "jar", "class", "js", "vbs");

    private final IncidentRepository incidentRepository;
    private final EvidenceFileRepository evidenceFileRepository;
    private final EvidenceVersionRepository evidenceVersionRepository;
    private final EvidenceStorage evidenceStorage;
    private final ApplicationConsentRepository consents;
    private final SupplementRequestRepository supplementRequests;

    public CustomerEvidenceUploadService(IncidentRepository incidentRepository,
                                         EvidenceFileRepository evidenceFileRepository,
                                         EvidenceVersionRepository evidenceVersionRepository,
                                         EvidenceStorage evidenceStorage) {
        this(incidentRepository, evidenceFileRepository, evidenceVersionRepository, evidenceStorage, null, null);
    }

    @Autowired
    public CustomerEvidenceUploadService(IncidentRepository incidentRepository,
                                         EvidenceFileRepository evidenceFileRepository,
                                         EvidenceVersionRepository evidenceVersionRepository,
                                         EvidenceStorage evidenceStorage,
                                         ApplicationConsentRepository consents,
                                         SupplementRequestRepository supplementRequests) {
        this.incidentRepository = incidentRepository;
        this.evidenceFileRepository = evidenceFileRepository;
        this.evidenceVersionRepository = evidenceVersionRepository;
        this.evidenceStorage = evidenceStorage;
        this.consents = consents;
        this.supplementRequests = supplementRequests;
    }

    @Transactional
    public UploadedEvidence upload(Long customerId, Long incidentId, String documentType,
                                   boolean refundTarget, boolean compensationTarget,
                                   MultipartFile file) {
        return upload(customerId, incidentId, documentType, refundTarget, compensationTarget, null, null, file);
    }

    @Transactional
    public UploadedEvidence upload(Long customerId, Long incidentId, String documentType,
                                   boolean refundTarget, boolean compensationTarget,
                                   Long supplementRequestId, String purpose, MultipartFile file) {
        boolean amendment = "AMENDMENT".equals(purpose);
        boolean additional = "ADDITIONAL_EVIDENCE".equals(purpose);
        var incident = (additional || consents != null
                ? incidentRepository.findCustomerIncidentForUpdate(incidentId, customerId)
                : incidentRepository.findByIdAndCustomer_Id(incidentId, customerId))
                .orElseThrow(IncidentNotFoundException::new);
        if (additional && (incident.isDraft() || incident.getSubmittedAt() == null
                || "CLOSED".equals(incident.getStatus()) || supplementRequestId != null)) {
            throw new AdditionalEvidenceNotAllowedException();
        }
        if (!incident.isDraft() && supplementRequestId == null && !amendment && !additional) {
            throw new DraftUpdateNotAllowedException();
        }
        if (supplementRequestId != null) {
            var request = supplementRequests.findByIdAndIncident_IdAndIncident_Customer_Id(
                    supplementRequestId, incidentId, customerId)
                    .filter(item -> "SENT".equals(item.getStatus()))
                    .orElseThrow(DraftUpdateNotAllowedException::new);
            refundTarget = request.isRefundTarget();
            compensationTarget = request.isCompensationTarget();
        }
        String normalizedDocumentType = documentType == null ? "" : documentType.trim().toUpperCase(Locale.ROOT);
        if (additional && !ADDITIONAL_DOCUMENT_TYPES.contains(normalizedDocumentType)) {
            throw new IllegalArgumentException("This document type cannot be added after submission.");
        }
        boolean recordedConsents = consents != null
                && consents.existsByIncident_IdAndConsentType(incidentId, CustomerConsentPolicy.PRIVACY)
                && consents.existsByIncident_IdAndConsentType(incidentId, CustomerConsentPolicy.EXTERNAL_AI);
        if (!DocumentType.PRIVACY_CONSENT.name().equals(normalizedDocumentType)
                && !recordedConsents
                && !evidenceFileRepository.existsByIncident_IdAndDocumentType(incidentId, DocumentType.PRIVACY_CONSENT.name())) {
            throw new IllegalStateException("PRIVACY_CONSENT file must be uploaded first.");
        }
        validate(normalizedDocumentType, file);

        var stored = evidenceStorage.store(incident.getIncidentNumber(), file);
        var evidenceFile = evidenceFileRepository.save(new EvidenceFile(
                incident, normalizedDocumentType,
                refundTarget, compensationTarget, amendment ? "AMENDMENT_PENDING" : "UPLOADED", "CUSTOMER"));
        var evidenceVersion = evidenceVersionRepository.save(new EvidenceVersion(
                evidenceFile, 1, stored.storageKey(), file.getOriginalFilename(),
                file.getContentType(), stored.sizeBytes(), stored.sha256(),
                "UPLOADED", "PENDING"));
        return new UploadedEvidence(evidenceFile, evidenceVersion);
    }

    @Transactional
    public List<UploadedEvidence> uploadBatch(Long customerId, Long incidentId, String documentType,
                                              boolean refundTarget, boolean compensationTarget,
                                              List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("files must not be empty.");
        }
        long totalSize = files.stream().mapToLong(MultipartFile::getSize).sum();
        if (totalSize > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("batch files must not exceed 200 MB in total.");
        }

        return files.stream()
                .map(file -> upload(customerId, incidentId, documentType,
                        refundTarget, compensationTarget, file))
                .toList();
    }

    private void validate(String documentType, MultipartFile file) {
        if (documentType == null || documentType.isBlank()) {
            throw new IllegalArgumentException("documentType must not be blank.");
        }
        if (DocumentType.find(documentType).isEmpty()) {
            throw new IllegalArgumentException("This document type is not supported.");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file must not be empty.");
        }
        long maxSize = maxSizeFor(file.getContentType());
        if (file.getSize() > maxSize) {
            throw new IllegalArgumentException("file must not exceed " + maxSize / (1024 * 1024) + " MB.");
        }
        String originalName = file.getOriginalFilename();
        String extension = extensionOf(originalName);
        if (BLOCKED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Executable files are not supported.");
        }
        if (file.getContentType() == null
                || !ALLOWED_CONTENT_TYPES.contains(file.getContentType().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("This file type is not supported.");
        }
    }

    private long maxSizeFor(String contentType) {
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("audio/")) {
            return MAX_AUDIO_SIZE;
        }
        if (contentType != null && contentType.equalsIgnoreCase("application/pdf")) {
            return MAX_DOCUMENT_SIZE;
        }
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            return MAX_IMAGE_SIZE;
        }
        return MAX_DOCUMENT_SIZE;
    }

    private String extensionOf(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "";
        }
        int dot = originalName.lastIndexOf('.');
        return dot < 0 ? "" : originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public record UploadedEvidence(EvidenceFile evidenceFile, EvidenceVersion evidenceVersion) {
    }
}
