package com.withwon.integration.ai.dto;

import com.withwon.domain.ai.AiAnalysisVersion;
import com.withwon.domain.ai.AiJob;
import com.withwon.domain.timeline.TimelineEvent;
import java.util.List;

/**
 * 사건 하나의 분석 조회 결과(직원-8, 명세 EMP-05). summary는 보여 줄 요약 결과이고 없으면 null, events는 보여 줄 타임라인 항목이며 없으면 빈 목록이다.
 * 타임라인 항목은 timeline_events 행이고 dto TimelineEvent와 이름이 같아 여기서는 domain 쪽을 import한다.
 */
public record IncidentAnalysis(List<Job> jobs, List<Version> versions, Version summary, List<TimelineEvent> events) {

    /** evidenceVersionId는 서류 읽기(READ) 작업만 값이 있고 분석 작업은 null이다. */
    public record Job(AiJob job, Long evidenceVersionId) {
    }

    /** outdated는 이 결과를 만든 작업이 같은 종류의 최신 작업이 아니라는 뜻이다. */
    public record Version(AiJob job, AiAnalysisVersion version, boolean outdated) {
    }
}
