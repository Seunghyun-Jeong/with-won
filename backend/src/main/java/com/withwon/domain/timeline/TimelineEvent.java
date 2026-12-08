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
 * AI 행은 고치지 않는다. 담당자가 수정, 제외(직원-19)하면 새 행(source_type EMPLOYEE)을 더하고 previous_event_id로 이전 행을 가리켜
 * AI 원본과 수정 이력이 남는다. 다른 행이 가리키지 않는 행이 지금 보이는 행이다(domain.timeline.VisibleTimeline).
 * 정렬 컬럼이 없어 id 순서가 시각순이 아니다. AI 행은 id 순서가 TimelineService가 정한 순서이고, 담당자가 더한 행은 조회할 때 정렬한다(VisibleTimeline).
 * 은행 이벤트 컬럼(bank_event_id)은 다루지 않는다.
 * AI 분석 결과 dto(integration.ai.dto.TimelineEvent)와 이름이 같으니 둘이 만나는 곳에서는 이쪽을 import하고 dto는 var로 받는다.
 */
@Entity
@Table(name = "timeline_events")
public class TimelineEvent {

    // source_type 값은 팀원과 정할 값이다.
    public static final String SOURCE_AI = "AI";
    public static final String SOURCE_EMPLOYEE = "EMPLOYEE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "analysis_version_id")
    private Long analysisVersionId;

    @Column(name = "previous_event_id")
    private Long previousEventId;

    @Column(name = "edited_by")
    private Long editedBy;

    @Column(name = "edit_reason", columnDefinition = "TEXT")
    private String editReason;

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

    private TimelineEvent(Long incidentId, Long analysisVersionId, Long previousEventId, LocalDateTime occurredAt,
                          TimePrecision timePrecision, String description, String evidenceData, boolean excluded,
                          Long editedBy, String editReason) {
        this.incidentId = incidentId;
        this.analysisVersionId = analysisVersionId;
        this.previousEventId = previousEventId;
        this.occurredAt = occurredAt;
        this.timePrecision = timePrecision;
        this.sourceType = SOURCE_EMPLOYEE;
        this.description = description;
        this.evidenceData = evidenceData;
        this.excluded = excluded;
        this.editedBy = editedBy;
        this.editReason = editReason;
    }

    /** 담당자가 더한 항목. 사건 단위라 분석 결과에 묶지 않는다(변경안을 승인해도 남도록). */
    public static TimelineEvent employeeAdded(Long incidentId, LocalDateTime occurredAt, TimePrecision timePrecision,
                                              String description, String evidenceData, Long employeeId, String reason) {
        return new TimelineEvent(incidentId, null, null, occurredAt, timePrecision, description, evidenceData, false,
                employeeId, reason);
    }

    /** previous를 고친 새 행. 분석 결과는 previous 것을 물려받아 같은 결과에서 계속 보인다. */
    public static TimelineEvent employeeEdited(TimelineEvent previous, LocalDateTime occurredAt, TimePrecision timePrecision,
                                               String description, String evidenceData, Long employeeId, String reason) {
        return new TimelineEvent(previous.incidentId, previous.analysisVersionId, previous.id, occurredAt, timePrecision,
                description, evidenceData, false, employeeId, reason);
    }

    /** previous의 내용을 복사해 제외로 표시한 새 행 */
    public static TimelineEvent employeeExcluded(TimelineEvent previous, Long employeeId, String reason) {
        return new TimelineEvent(previous.incidentId, previous.analysisVersionId, previous.id, previous.occurredAt,
                previous.timePrecision, previous.description, previous.evidenceData, true, employeeId, reason);
    }

    public Long getId() {
        return id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public Long getPreviousEventId() {
        return previousEventId;
    }

    public String getSourceType() {
        return sourceType;
    }

    public Long getEditedBy() {
        return editedBy;
    }

    public String getEditReason() {
        return editReason;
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
