package com.withwon.employee.review.controller;

import com.withwon.domain.review.ApplicationReview;

import java.time.LocalDateTime;

public record NoteCreatedResponse(
        Long noteId,
        LocalDateTime createdAt
) {

    public static NoteCreatedResponse from(ApplicationReview review) {
        return new NoteCreatedResponse(review.getId(), review.getCreatedAt());
    }
}
