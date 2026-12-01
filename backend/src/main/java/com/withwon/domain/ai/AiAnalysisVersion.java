package com.withwon.domain.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * AI 분석 결과 한 건(직원-4). 분석 작업(TIMELINE, SUMMARY, DOC_CHECK, TAGGING) 하나가 성공하면 행 하나를 저장한다(ai_job_id가 UNIQUE).
 * 타임라인 항목은 analysis_data에 다시 넣지 않고 timeline_events에만 둔다(두 벌이 되지 않게). 요약, 서류 점검, 태깅 결과는 analysis_data에 둔다
 * (별도 테이블을 만들지 않는다. 11-30 결정). version_no는 사건 안에서 종류를 가리지 않고 늘어나는 순번이고, 종류는 analysis_data.type이다.
 * 검토 컬럼(review_data, reviewed_by, reviewed_at)은 담당자 확정(직원-19)이 채우므로 여기서는 다루지 않는다.
 */
@Entity
@Table(name = "ai_analysis_versions")
public class AiAnalysisVersion {

    // review_status 값은 팀원과 정할 값이다. 지금은 담당자가 아직 확정하지 않은 상태를 PENDING으로 쓴다.
    public static final String REVIEW_PENDING = "PENDING";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "ai_job_id", nullable = false, unique = true)
    private Long aiJobId;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "source_incident_version", nullable = false)
    private Long sourceIncidentVersion;

    @Column(name = "analysis_data", nullable = false, columnDefinition = "json")
    private String analysisData;

    @Column(name = "review_status", nullable = false, length = 24)
    private String reviewStatus;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected AiAnalysisVersion() {
    }

    public AiAnalysisVersion(Long incidentId, Long aiJobId, int versionNo, Long sourceIncidentVersion,
                             String analysisData) {
        this.incidentId = incidentId;
        this.aiJobId = aiJobId;
        this.versionNo = versionNo;
        this.sourceIncidentVersion = sourceIncidentVersion;
        this.analysisData = analysisData;
        this.reviewStatus = REVIEW_PENDING;
    }

    public Long getId() {
        return id;
    }

    public Long getAiJobId() {
        return aiJobId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public String getAnalysisData() {
        return analysisData;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
