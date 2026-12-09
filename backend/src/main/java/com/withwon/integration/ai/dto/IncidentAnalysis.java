package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.incident.FraudMethod;
import com.withwon.domain.timeline.VisibleTimeline;
import java.util.List;

/**
 * 사건 하나의 분석 조회 결과(직원-8, 명세 EMP-05). summary는 보여 줄 요약 결과이고 없으면 null, events는 지금 보이는 타임라인 항목(시간순)이며 없으면 빈 목록이다.
 * changes는 승인을 기다리는 변경안(직원-23)이다. fraudType은 사건 분류이고 결과가 없으면 null이다.
 */
public record IncidentAnalysis(List<Job> jobs, List<Version> versions, Version summary, List<VisibleTimeline.Visible> events,
        List<Change> changes, FraudResult fraudType) {

    /** evidenceVersionId는 서류 읽기(READ) 작업만 값이 있고 분석 작업은 null이다. */
    public record Job(AiJob job, Long evidenceVersionId) {
    }

    /** 승인을 기다리는 변경안 하나(직원-23). version은 새 결과이고 beforeVersionId는 비교할 "전" 버전이다. */
    public record Change(AiAnalysisVersion version, AiJob job, Long beforeVersionId) {
    }

    /** outdated는 이 결과를 만든 작업이 같은 종류의 최신 작업이 아니라는 뜻이다. */
    public record Version(AiJob job, AiAnalysisVersion version, boolean outdated) {
    }

    /**
     * 사건 분류. 수법(stored)은 결과가 있는 가장 최근 사건 분류 작업의 것이고, 수단(methods)은 가장 최근 태깅 결과에서 코드가 바꾼 것에, 사건 거래의 접속 기록이 원격이나 새 기기면 원격 이체를 더한 것이다.
     * outdated는 수법 결과를 만든 작업이 가장 최근 사건 분류 작업이 아니라는 뜻이다.
     */
    public record FraudResult(StoredFraudType stored, List<FraudMethod> methods, boolean outdated) {
    }
}
