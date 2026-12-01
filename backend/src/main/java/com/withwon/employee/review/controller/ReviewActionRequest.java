package com.withwon.employee.review.controller;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.withwon.domain.review.ReviewType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 검토 저장 요청(EMP-09). payload는 같은 본문의 reviewType을 보고 종류별 record로 바꾼다. version은 사건 버전(incidents.version)이다.
 * 대상 id는 payload 안에 있어(changeId, eventId, evidenceFileId, discrepancyId) 최상위 targetId는 받지 않는다.
 */
public record ReviewActionRequest(
        @NotNull ReviewType reviewType,
        @NotBlank String action,
        @NotNull @Valid
        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXTERNAL_PROPERTY, property = "reviewType", visible = true)
        @JsonSubTypes({
                @JsonSubTypes.Type(value = AiChangePayload.class, name = "AI_CHANGE"),
                @JsonSubTypes.Type(value = TimelinePayload.class, name = "TIMELINE"),
                @JsonSubTypes.Type(value = ClassificationPayload.class, name = "CLASSIFICATION"),
                @JsonSubTypes.Type(value = DiscrepancyPayload.class, name = "DISCREPANCY")})
        ReviewPayload payload,
        String reason,
        @NotNull Long version) {
}
