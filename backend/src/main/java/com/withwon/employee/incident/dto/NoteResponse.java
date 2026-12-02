package com.withwon.employee.incident.dto;

import com.withwon.domain.review.ApplicationReview;

import java.time.LocalDateTime;

public record NoteResponse(
        Long noteId,
        Long employeeId,
        String content,
        LocalDateTime createdAt
) {

    public static NoteResponse from(ApplicationReview review) {
        return new NoteResponse(
                review.getId(), review.getEmployeeId(), review.getNote(), review.getCreatedAt());
    }
}
