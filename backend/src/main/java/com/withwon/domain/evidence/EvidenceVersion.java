package com.withwon.domain.evidence;

import com.withwon.domain.ai.ExtractionStatus;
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
@Table(name = "evidence_versions")
public class EvidenceVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "evidence_file_id", nullable = false)
    private EvidenceFile evidenceFile;

    @Column(name = "version_no", nullable = false)
    private Integer versionNo;

    @Column(name = "storage_key", nullable = false, unique = true, length = 500)
    private String storageKey;

    @Column(name = "masked_storage_key", unique = true, length = 500)
    private String maskedStorageKey;

    @Column(name = "masked_mime_type", length = 100)
    private String maskedMimeType;

    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "extraction_status", nullable = false, length = 24)
    private String extractionStatus;

    @Column(name = "extracted_chunks", columnDefinition = "json")
    private String extractedChunks;

    @Column(name = "masked_chunks", columnDefinition = "json")
    private String maskedChunks;

    @Column(name = "customer_confirmation", columnDefinition = "json")
    private String customerConfirmation;

    @Column(name = "extraction_error", length = 255)
    private String extractionError;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected EvidenceVersion() {
    }

    public EvidenceVersion(EvidenceFile evidenceFile, Integer versionNo, String storageKey,
                           String originalName, String mimeType, Long sizeBytes, String sha256,
                           String status, String extractionStatus) {
        this.evidenceFile = evidenceFile;
        this.versionNo = versionNo;
        this.storageKey = storageKey;
        this.originalName = originalName;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.status = status;
        this.extractionStatus = extractionStatus;
    }

    /** 텍스트 추출 완료(직원-4). 원문 fragment와 마스킹된 fragment JSON을 저장하고 PENDING에서 DONE으로 바꾼다. */
    public void completeExtraction(String extractedChunks, String maskedChunks) {
        this.extractionStatus = ExtractionStatus.DONE.name();
        this.extractedChunks = extractedChunks;
        this.maskedChunks = maskedChunks;
        this.extractionError = null;
    }

    /** 개인정보를 가린 사본을 저장한 키와 종류. 사본을 만들지 못한 서류는 호출하지 않아 둘 다 null로 남는다. */
    public void attachMaskedCopy(String maskedStorageKey, String maskedMimeType) {
        this.maskedStorageKey = maskedStorageKey;
        this.maskedMimeType = maskedMimeType;
    }

    /** 텍스트 추출 실패(직원-4). reason은 화면에 보일 이유이고 255자 안으로 자른다. */
    public void failExtraction(String reason) {
        this.extractionStatus = ExtractionStatus.FAILED.name();
        this.extractionError = reason.length() > 255 ? reason.substring(0, 255) : reason;
    }

    /** 고객이 서류 내용을 확인한 결과(CustomerConfirmation JSON). 서류를 다시 올리면 새 버전이라 확인도 새로 받는다. */
    public void confirmByCustomer(String customerConfirmation) {
        this.customerConfirmation = customerConfirmation;
    }

    public Long getId() {
        return id;
    }

    public EvidenceFile getEvidenceFile() {
        return evidenceFile;
    }

    public Integer getVersionNo() {
        return versionNo;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getMaskedStorageKey() {
        return maskedStorageKey;
    }

    public String getMaskedMimeType() {
        return maskedMimeType;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getMimeType() {
        return mimeType;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public String getStatus() {
        return status;
    }

    public String getExtractionStatus() {
        return extractionStatus;
    }

    public String getExtractedChunks() {
        return extractedChunks;
    }

    public String getMaskedChunks() {
        return maskedChunks;
    }

    public String getCustomerConfirmation() {
        return customerConfirmation;
    }

    public String getExtractionError() {
        return extractionError;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
