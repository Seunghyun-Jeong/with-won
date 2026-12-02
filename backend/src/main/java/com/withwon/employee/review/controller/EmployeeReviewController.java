package com.withwon.employee.review.controller;

import com.withwon.auth.AuthSessionService;
import com.withwon.employee.review.service.ApplicationConfirmService;
import com.withwon.employee.review.service.EmployeeReviewService;
import com.withwon.employee.review.service.NoteService;
import com.withwon.employee.review.service.ReviewDataService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employee")
public class EmployeeReviewController {

    private final EmployeeReviewService service;
    private final ReviewDataService data;
    private final NoteService noteService;
    private final ApplicationConfirmService confirmService;

    public EmployeeReviewController(EmployeeReviewService service, ReviewDataService data, NoteService noteService,
            ApplicationConfirmService confirmService) {
        this.service = service;
        this.data = data;
        this.noteService = noteService;
        this.confirmService = confirmService;
    }

    @GetMapping("/incidents/{incidentId}/review-data")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ReviewDataResponse get(Authentication authentication, @PathVariable Long incidentId,
            @RequestParam(defaultValue = ReviewDataService.SECTION_EVIDENCE) String section) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return data.get(principal.userId(), incidentId, section);
    }

    @PostMapping("/incidents/{incidentId}/review-actions")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ReviewActionResponse save(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody ReviewActionRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return service.save(principal.userId(), incidentId, request);
    }

    // EMP-19. 고객에게 비공개.
    @PostMapping("/incidents/{incidentId}/notes")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<NoteCreatedResponse> createNote(Authentication authentication, @PathVariable Long incidentId,
            @Valid @RequestBody CreateNoteRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        var note = noteService.create(principal.userId(), incidentId, request.content());
        return ResponseEntity.status(HttpStatus.CREATED).body(NoteCreatedResponse.from(note));
    }

    // EMP-15. 심사 결정(EMP-32)과 분리된, 신청서 제출본에 대한 담당자 확정.
    @PostMapping("/applications/{applicationId}/confirm")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ConfirmApplicationResponse confirmApplication(Authentication authentication, @PathVariable Long applicationId,
            @Valid @RequestBody ConfirmApplicationRequest request) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return confirmService.confirm(principal.userId(), applicationId, request);
    }
}
