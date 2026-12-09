package com.withwon.employee.compensation.controller;

import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.service.PersonalInfoMask;

import java.util.List;

/** 점검 항목 한 줄의 근거(태그) 하나. AI 원본(text)과 담당자용 텍스트(displayText)를 같이 준다. */
public record CheckItemReferenceResponse(
        String text,
        String displayText,
        String status,
        List<EvidenceQuoteResponse> evidence,
        List<String> unknownLabels,
        List<String> unverifiedAmounts
) {

    public static CheckItemReferenceResponse from(TagItem tag) {
        var finding = tag.finding();
        return new CheckItemReferenceResponse(
                PersonalInfoMask.mask(finding.text()), PersonalInfoMask.mask(finding.displayText()), finding.status().name(),
                finding.evidence().stream().map(e -> new EvidenceQuoteResponse(PersonalInfoMask.mask(e.quote()), e.verified())).toList(),
                finding.unknownLabels(), finding.unverifiedAmounts());
    }
}
