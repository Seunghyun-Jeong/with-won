package com.withwon.customer.evidence.service;

import com.withwon.customer.evidence.controller.AdditionalEvidenceNotAllowedException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerEvidenceUploadServiceTest {

    private IncidentRepository incidentRepository;
    private EvidenceFileRepository evidenceFileRepository;
    private EvidenceVersionRepository evidenceVersionRepository;
    private EvidenceStorage evidenceStorage;
    private CustomerEvidenceUploadService service;

    @BeforeEach
    void setUp() {
        incidentRepository = mock(IncidentRepository.class);
        evidenceFileRepository = mock(EvidenceFileRepository.class);
        evidenceVersionRepository = mock(EvidenceVersionRepository.class);
        evidenceStorage = mock(EvidenceStorage.class);
        when(evidenceFileRepository.existsByIncident_IdAndDocumentType(11L, "PRIVACY_CONSENT")).thenReturn(true);
        service = new CustomerEvidenceUploadService(
                incidentRepository, evidenceFileRepository, evidenceVersionRepository, evidenceStorage);
    }

    @Test
    void uploadsCustomerEvidenceToOwnedDraftIncident() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incident.getId()).thenReturn(11L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(evidenceStorage.store(any(), any())).thenReturn(
                new EvidenceStorage.StoredEvidence("evidence-key", "hash", 4L));
        when(evidenceFileRepository.save(any(EvidenceFile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(evidenceVersionRepository.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var file = new MockMultipartFile("file", "id.jpg", "image/jpeg", new byte[]{1, 2, 3, 4});
        var uploaded = service.upload(7L, 11L, "ID_CARD", true, false, file);

        assertEquals("ID_CARD", uploaded.evidenceFile().getDocumentType());
        assertEquals("evidence-key", uploaded.evidenceVersion().getStorageKey());
        verify(evidenceStorage).store(11L, file);
    }

    @Test
    void rejectsEvidenceForSubmittedIncident() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(false);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        var file = new MockMultipartFile("file", "id.jpg", "image/jpeg", new byte[]{1});

        assertThrows(DraftUpdateNotAllowedException.class,
                () -> service.upload(7L, 11L, "ID_CARD", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void storesAdditionalEvidenceOnAnOpenSubmittedIncident() {
        var incident = new Incident(null, "DRAFT", null);
        incident.submit(LocalDateTime.of(2026, 12, 1, 12, 0));
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        when(evidenceStorage.store(any(), any())).thenReturn(new EvidenceStorage.StoredEvidence("evidence-key", "hash", 1L));
        when(evidenceFileRepository.save(any(EvidenceFile.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(evidenceVersionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var file = new MockMultipartFile("file", "transfer.pdf", "application/pdf", new byte[]{1});

        var uploaded = service.upload(7L, 11L, "TRANSFER_HISTORY", true, false, null, "ADDITIONAL_EVIDENCE", file);

        assertEquals("TRANSFER_HISTORY", uploaded.evidenceFile().getDocumentType());
        assertEquals("UPLOADED", uploaded.evidenceFile().getStatus());
        assertEquals("transfer.pdf", uploaded.evidenceVersion().getOriginalName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "CLOSED"})
    void rejectsAdditionalEvidenceOnDraftOrClosedIncidents(String status) {
        var incident = new Incident(null, "DRAFT", null);
        if ("CLOSED".equals(status)) {
            incident.submit(LocalDateTime.of(2026, 12, 1, 12, 0));
            incident.close(LocalDateTime.of(2026, 12, 2, 12, 0));
        }
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        var file = new MockMultipartFile("file", "transfer.pdf", "application/pdf", new byte[]{1});

        assertThrows(AdditionalEvidenceNotAllowedException.class,
                () -> service.upload(7L, 11L, "TRANSFER_HISTORY", true, false, null, "ADDITIONAL_EVIDENCE", file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsAdditionalUploadForOfficialApplicationDocument() {
        var incident = new Incident(null, "DRAFT", null);
        incident.submit(LocalDateTime.of(2026, 12, 1, 12, 0));
        when(incidentRepository.findCustomerIncidentForUpdate(11L, 7L)).thenReturn(Optional.of(incident));
        var file = new MockMultipartFile("file", "application.pdf", "application/pdf", new byte[]{1});

        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "RELIEF_APPLICATION", true, false, null, "ADDITIONAL_EVIDENCE", file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsUnsupportedFileType() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        var file = new MockMultipartFile("file", "archive.zip", "application/zip", new byte[]{1});

        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "EVIDENCE", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsUnsupportedDocumentType() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        var file = new MockMultipartFile("file", "document.pdf", "application/pdf", new byte[]{1});

        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "UNKNOWN_DOCUMENT", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsRemovedDocumentTypeIdCopy() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        var file = new MockMultipartFile("file", "id.jpg", "image/jpeg", new byte[]{1});

        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "ID_COPY", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsEvidenceWhenConsentFileIsNotUploaded() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(evidenceFileRepository.existsByIncident_IdAndDocumentType(11L, "PRIVACY_CONSENT"))
                .thenReturn(false);

        var file = new MockMultipartFile("file", "id.jpg", "image/jpeg", new byte[]{1});

        assertThrows(IllegalStateException.class,
                () -> service.upload(7L, 11L, "ID_CARD", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsIncidentNotOwnedByCustomer() {
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.empty());

        var file = new MockMultipartFile("file", "id.jpg", "image/jpeg", new byte[]{1});

        assertThrows(IncidentNotFoundException.class,
                () -> service.upload(7L, 11L, "ID_CARD", false, false, file));
    }

    @Test
    void uploadsAnyNumberOfEvidenceFilesAsOneBatch() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incident.getId()).thenReturn(11L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(evidenceStorage.store(any(), any())).thenReturn(
                new EvidenceStorage.StoredEvidence("evidence-key", "hash", 1L));
        when(evidenceFileRepository.save(any(EvidenceFile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(evidenceVersionRepository.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "transcript-1.txt", "text/plain", new byte[]{1}),
                new MockMultipartFile("files", "transcript-2.txt", "text/plain", new byte[]{2}));

        var uploaded = service.uploadBatch(7L, 11L, "TRANSCRIPT", false, false, files);

        assertEquals(2, uploaded.size());
        verify(evidenceStorage).store(11L, files.get(0));
        verify(evidenceStorage).store(11L, files.get(1));
    }

    @Test
    void appliesDifferentSizeLimitsToImagesAndAudio() {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));

        var image = new MockMultipartFile("file", "large.jpg", "image/jpeg", new byte[10 * 1024 * 1024 + 1]);
        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "PHOTO", false, false, image));

        var audio = new MockMultipartFile("file", "large.mp3", "audio/mpeg", new byte[50 * 1024 * 1024 + 1]);
        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "CALL_RECORDING", false, false, audio));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @Test
    void rejectsBatchWhenTotalSizeExceedsOperationalLimit() {
        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "one.mp3", "audio/mpeg", new byte[100 * 1024 * 1024]),
                new MockMultipartFile("files", "two.mp3", "audio/mpeg", new byte[100 * 1024 * 1024 + 1]));

        assertThrows(IllegalArgumentException.class,
                () -> service.uploadBatch(7L, 11L, "CALL_RECORDING", false, false, files));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "photo.gif, image/gif",
            "photo.gif, application/octet-stream",
            "photo.webp, image/webp",
            "run.exe, application/octet-stream",
            "noext, application/octet-stream",
            "sheet.xlsx, application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"})
    void rejectsFilesTheCustomerAppDoesNotAccept(String name, String contentType) {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        var file = new MockMultipartFile("file", name, contentType, new byte[]{1});

        assertThrows(IllegalArgumentException.class,
                () -> service.upload(7L, 11L, "EVIDENCE", false, false, file));
        verify(evidenceStorage, never()).store(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "note.hwp, application/octet-stream",
            "note.hwpx, application/octet-stream",
            "voice.m4a, audio/x-m4a",
            "voice.m4a, audio/mp4",
            "SCAN.PDF, application/pdf",
            "photo.JPG, image/jpeg"})
    void acceptsFilesTheCustomerAppAccepts(String name, String contentType) {
        Incident incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incident.getId()).thenReturn(11L);
        when(incidentRepository.findByIdAndCustomer_Id(11L, 7L)).thenReturn(Optional.of(incident));
        when(evidenceStorage.store(any(), any())).thenReturn(new EvidenceStorage.StoredEvidence("evidence-key", "hash", 1L));
        when(evidenceFileRepository.save(any(EvidenceFile.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(evidenceVersionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var file = new MockMultipartFile("file", name, contentType, new byte[]{1});

        service.upload(7L, 11L, "EVIDENCE", false, false, file);

        verify(evidenceStorage).store(11L, file);
    }
}
