package com.withwon.customer.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.customer.evidence.service.CustomerEvidenceUploadService;
import com.withwon.customer.evidence.service.CustomerEvidenceAccessService;
import com.withwon.domain.evidence.EvidenceQueryService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/customer/incidents/{incidentId}/evidences")
public class CustomerEvidenceController {

    private final CustomerEvidenceUploadService uploadService;
    private final CustomerEvidenceAccessService accessService;
    private final EvidenceQueryService queryService;

    public CustomerEvidenceController(CustomerEvidenceUploadService uploadService,
                                      CustomerEvidenceAccessService accessService,
                                      EvidenceQueryService queryService) {
        this.uploadService = uploadService;
        this.accessService = accessService;
        this.queryService = queryService;
    }

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<CustomerEvidenceListResponse>> list(
            Authentication authentication,
            @PathVariable Long incidentId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var evidences = queryService.findIncidentEvidenceFiles(principal.userId(), incidentId)
                .stream()
                .map(evidenceFile -> CustomerEvidenceListResponse.from(
                        incidentId,
                        evidenceFile,
                        queryService.findEvidenceVersions(principal.userId(), evidenceFile.getId())
                                .stream()
                                .findFirst()
                                .orElse(null)))
                .toList();
        return ResponseEntity.ok(evidences);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<EvidenceUploadResponse> upload(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestParam("documentType") String documentType,
            @RequestParam(name = "refundTarget", defaultValue = "false") boolean refundTarget,
            @RequestParam(name = "compensationTarget", defaultValue = "false") boolean compensationTarget,
            @RequestParam(required = false) Long supplementRequestId,
            @RequestParam(required = false) String purpose,
            @RequestPart("file") MultipartFile file) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var uploaded = supplementRequestId == null && purpose == null
                ? uploadService.upload(principal.userId(), incidentId, documentType, refundTarget, compensationTarget, file)
                : uploadService.upload(principal.userId(), incidentId, documentType,
                    refundTarget, compensationTarget, supplementRequestId, purpose, file);
        return ResponseEntity.status(201)
                .body(EvidenceUploadResponse.from(uploaded.evidenceFile(), uploaded.evidenceVersion()));
    }

    @PostMapping(path = "/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<EvidenceUploadResponse>> uploadBatch(
            Authentication authentication,
            @PathVariable Long incidentId,
            @RequestParam("documentType") String documentType,
            @RequestParam(name = "refundTarget", defaultValue = "false") boolean refundTarget,
            @RequestParam(name = "compensationTarget", defaultValue = "false") boolean compensationTarget,
            @RequestPart("files") List<MultipartFile> files) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var uploaded = uploadService.uploadBatch(principal.userId(), incidentId, documentType,
                refundTarget, compensationTarget, files);
        return ResponseEntity.status(201)
                .body(uploaded.stream()
                        .map(item -> EvidenceUploadResponse.from(item.evidenceFile(), item.evidenceVersion()))
                        .toList());
    }

    @GetMapping("/{evidenceFileId}/content")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Resource> content(
            Authentication authentication,
            @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId,
            @RequestParam(name = "preview", defaultValue = "false") boolean preview) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var downloaded = accessService.load(principal.userId(), incidentId, evidenceFileId);
        return fileResponse(downloaded.version().getMimeType(), downloaded.version().getOriginalName(),
                downloaded.version().getSizeBytes(), preview).body(downloaded.resource());
    }

    // 개인정보를 가린 사본만 준다. 사본을 만들지 않는 형식(녹음, txt)은 원본을 주고, X-Evidence-Copy로 어느 쪽인지 알린다.
    @GetMapping("/{evidenceFileId}/masked-content")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Resource> maskedContent(
            Authentication authentication,
            @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId,
            @RequestParam(name = "preview", defaultValue = "false") boolean preview) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var shown = accessService.loadPreview(principal.userId(), incidentId, evidenceFileId);
        return fileResponse(shown.mimeType(), shown.fileName(), shown.sizeBytes(), preview)
                .header("X-Evidence-Copy", shown.masked() ? "MASKED" : "ORIGINAL")
                .body(shown.resource());
    }

    private static ResponseEntity.BodyBuilder fileResponse(String mimeType, String fileName, long sizeBytes,
                                                           boolean preview) {
        MediaType mediaType = MediaType.parseMediaType(mimeType);
        boolean inline = preview && (mediaType.getType().equals("image")
                || mediaType.getType().equals("audio")
                || mediaType.equals(MediaType.APPLICATION_PDF)
                || mediaType.equals(MediaType.TEXT_PLAIN));
        ContentDisposition disposition = inline
                ? ContentDisposition.inline().filename(fileName, StandardCharsets.UTF_8).build()
                : ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(sizeBytes)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff");
    }

    @DeleteMapping("/{evidenceFileId}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> delete(
            Authentication authentication,
            @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        accessService.delete(principal.userId(), incidentId, evidenceFileId);
        return ResponseEntity.noContent().build();
    }
}
