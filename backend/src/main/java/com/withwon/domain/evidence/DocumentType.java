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
    PRIVACY_CONSENT("개인정보 수집 동의서"),
    ID_CARD("신분증"),
    INCIDENT_CONFIRMATION("사건사고사실확인원"),
    TRANSFER_HISTORY("이체 내역 캡처"),
    RELIEF_APPLICATION("피해구제신청서"),
    PHOTO("사진"),
    CALL_RECORDING("통화 녹음"),
    TRANSCRIPT("대화 기록"),
    EVIDENCE("기타 증빙");

    private final String label;

    DocumentType(String label) {
        this.label = label;
    }

    /** 고객 화면 문구에 쓰는 한국어 이름 */
    public String label() {
        return label;
    }

    /** 목록에 없는 값이면 empty */
    public static Optional<DocumentType> find(String name) {
        return Arrays.stream(values()).filter(t -> t.name().equals(name)).findFirst();
    }
}
