package com.withwon.domain.evidence;

import java.util.Arrays;
import java.util.Optional;

/**
 * 서류 종류(evidence_files.document_type)의 값 목록. ERD case_document.doc_type에서 대리 신청 둘(PROXY_LETTER, PROXY_ID)을 뺀 것이다(11-24 대리 신청 삭제).
 * 담당자의 종류 수정(EMP-09 CLASSIFICATION)이 이 목록으로 검사하고, AI 자동 분류(직원-5, ClassifyService)가 이 목록 전부를 고를 수 있는 값으로 쓴다(OTHER = 어느 종류에도 맞지 않음).
 * 업로드 검사(CustomerEvidenceUploadService)와 필수 서류 체크리스트도 이걸 쓰게 할 것(팀원과 정함).
 */
public enum DocumentType {
    /** 피해구제신청서 */
    REFUND_FORM,
    /** 사건사고사실확인원 */
    POLICE_REPORT,
    /** 신분증 */
    ID_CARD,
    /** 통화 녹음 */
    RECORDING,
    /** 카톡 내보내기 */
    CHAT_EXPORT,
    /** 캡처 */
    CAPTURE,
    /** 기타 증빙 */
    OTHER;

    /** 목록에 없는 값이면 empty */
    public static Optional<DocumentType> find(String name) {
        return Arrays.stream(values()).filter(t -> t.name().equals(name)).findFirst();
    }
}
