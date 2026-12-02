package com.withwon.domain.evidence;

import java.util.Arrays;
import java.util.Optional;

/**
 * 서류 종류(evidence_files.document_type)의 값 목록. ERD case_document.doc_type에서 대리 신청 둘(PROXY_LETTER, PROXY_ID)을 뺀 것이다(11-24 대리 신청 삭제).
 * 12-02에 팀원 쪽 문자열로 통일했다. 팀원의 ID_COPY는 ID_CARD와 뜻이 같아 없앴다.
 * 고객 업로드 검사(CustomerEvidenceUploadService), 필수 서류 체크리스트(CustomerIncidentDetailResponse), 담당자의 종류 수정(EMP-09 CLASSIFICATION),
 * AI 자동 분류(직원-5, ClassifyService)가 모두 이 목록을 쓴다. 문자열로 같은 목록을 다시 적지 않는다.
 */
public enum DocumentType {
    /** 개인정보 수집 동의서 */
    PRIVACY_CONSENT,
    /** 신분증 */
    ID_CARD,
    /** 사건사고사실확인원 */
    INCIDENT_CONFIRMATION,
    /** 이체 내역 캡처 */
    TRANSFER_HISTORY,
    /** 피해구제신청서 */
    RELIEF_APPLICATION,
    /** 사진(문자, 카톡 등 캡처) */
    PHOTO,
    /** 통화 녹음 */
    CALL_RECORDING,
    /** 녹취록 */
    TRANSCRIPT,
    /** 기타 증빙 */
    EVIDENCE;

    /** 목록에 없는 값이면 empty */
    public static Optional<DocumentType> find(String name) {
        return Arrays.stream(values()).filter(t -> t.name().equals(name)).findFirst();
    }
}
