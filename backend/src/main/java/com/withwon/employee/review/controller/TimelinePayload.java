package com.withwon.employee.review.controller;

import com.withwon.domain.timeline.TimePrecision;
import com.withwon.integration.ai.dto.EvidenceReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;

/** TIMELINE payload. eventId는 UPDATE, EXCLUDE의 대상 행이고 event는 ADD, UPDATE의 새 내용이다. 어느 것이 필요한지는 서비스가 action으로 확인한다. */
public record TimelinePayload(Long eventId, @Valid EventInput event) implements ReviewPayload {

    public record EventInput(LocalDateTime occurredAt, @NotNull TimePrecision timePrecision, @NotBlank String description,
            @Valid List<EvidenceReference> evidence) {
    }
}
