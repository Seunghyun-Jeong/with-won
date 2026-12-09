package com.withwon.employee.evidence.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.evidence.service.EmployeeEvidenceAccessService;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/employee/incidents/{incidentId}/evidences")
public class EmployeeEvidenceController {

    private final EmployeeEvidenceAccessService accessService;

    public EmployeeEvidenceController(EmployeeEvidenceAccessService accessService) {
        this.accessService = accessService;
    }

    // EMP-12. 기본은 마스킹 사본이고 original=true일 때만 원본을 열며 그때는 VIEW_ORIGINAL로 기록한다. Range 헤더가 없으면 전체를 200으로, 있으면 요청받은 구간만 206으로 돌려준다
    // (PDF/음성 플레이어가 구간을 지정해서 이어서 읽거나 재생할 수 있게).
    @GetMapping("/{evidenceFileId}/content")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<?> content(
            Authentication authentication,
            @PathVariable Long incidentId,
            @PathVariable Long evidenceFileId,
            @RequestParam(required = false) Long evidenceVersionId,
            @RequestParam(defaultValue = "false") boolean original,
            @RequestHeader HttpHeaders headers) {
        AuthSessionService.SessionPrincipal principal =
                (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var downloaded = accessService.load(principal.userId(), incidentId, evidenceFileId, evidenceVersionId, original);
        Resource resource = downloaded.resource();
        MediaType mediaType = MediaType.parseMediaType(downloaded.mimeType());
        long contentLength = downloaded.sizeBytes();
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(downloaded.fileName(), StandardCharsets.UTF_8)
                .build();

        List<HttpRange> ranges = headers.getRange();
        if (ranges.isEmpty()) {
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .contentLength(contentLength)
                    .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .header("X-Content-Type-Options", "nosniff")
                    .body(resource);
        }

        HttpRange range = ranges.get(0);
        ResourceRegion region = new ResourceRegion(
                resource, range.getRangeStart(contentLength), range.getRangeEnd(contentLength) - range.getRangeStart(contentLength) + 1);
        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                .contentType(mediaType)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(region);
    }
}
