package com.withwon.domain.application;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "application_form_versions")
public class ApplicationFormVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(name = "version_no", nullable = false)
    private Integer versionNo;

    @Column(name = "version_type", nullable = false, length = 24)
    private String versionType;

    @Column(name = "form_data", nullable = false, columnDefinition = "json")
    private String formData;

    @Column(name = "schema_version", nullable = false, length = 20)
    private String schemaVersion;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected ApplicationFormVersion() {
    }

    public Long getId() {
        return id;
    }

    public ApplicationFormVersion(Application application, Integer versionNo, String versionType,
                                  String formData, String schemaVersion) {
        this.application = application;
        this.versionNo = versionNo;
        this.versionType = versionType;
        this.formData = formData;
        this.schemaVersion = schemaVersion;
    }

    public Integer getVersionNo() {
        return versionNo;
    }

    public Application getApplication() {
        return application;
    }

    public String getVersionType() {
        return versionType;
    }

    public String getFormData() {
        return formData;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void markSubmitted(LocalDateTime submittedAt) {
        this.versionType = "SUBMITTED";
        this.submittedAt = submittedAt;
    }

    // EMP-15: 담당자가 심사 전 신청서 제출본을 확정한다. 고객 제출 내용(form_data)은 그대로 두고 상태만 바꾼다.
    public void confirm() {
        this.versionType = "CONFIRMED";
    }
}
