package com.withwon.domain.timeline;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 타임라인 항목 한 줄(timeline_events). AI가 만든 항목은 source_type AI이고 analysis_version_id로 분석 결과에 묶인다.
 * 정렬 컬럼이 없어 만든 순서(id)가 시각순이다. 담당자 수정, 은행 이벤트 컬럼(edited_by, bank_event_id 등)은 다루지 않는다.
 * AI 분석 결과 dto(integration.ai.dto.TimelineEvent)와 이름이 같으니 둘이 만나는 곳에서는 이쪽을 import하고 dto는 var로 받는다.
 */
@Entity
@Table(name = "timeline_events")
public class TimelineEvent {

    // source_type 값은 팀원과 정할 값이다.
    public static final String SOURCE_AI = "AI";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "analysis_version_id")
    private Long analysisVersionId;

    @Column(name = "occurred_at")
    private LocalDateTime occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_precision", nullable = false, length = 24)
    private TimePrecision timePrecision;

    @Column(name = "source_type", nullable = false, length = 24)
    private String sourceType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "evidence_data", columnDefinition = "json")
    private String evidenceData;

    @Column(nullable = false)
    private boolean excluded;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected TimelineEvent() {
    }

    /** AI가 만든 항목. 제외(excluded)는 담당자가 정하므로 false로 시작한다. */
    public TimelineEvent(Long incidentId, Long analysisVersionId, LocalDateTime occurredAt, TimePrecision timePrecision,
                         String description, String evidenceData) {
        this.incidentId = incidentId;
        this.analysisVersionId = analysisVersionId;
        this.occurredAt = occurredAt;
        this.timePrecision = timePrecision;
        this.sourceType = SOURCE_AI;
        this.description = description;
        this.evidenceData = evidenceData;
        this.excluded = false;
    }

    public Long getId() {
        return id;
    }

    public Long getAnalysisVersionId() {
        return analysisVersionId;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public TimePrecision getTimePrecision() {
        return timePrecision;
    }

    public String getDescription() {
        return description;
    }

    public String getEvidenceData() {
        return evidenceData;
    }

    public boolean isExcluded() {
        return excluded;
    }
}
