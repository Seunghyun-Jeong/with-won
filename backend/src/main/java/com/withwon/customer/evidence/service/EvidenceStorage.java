package com.withwon.customer.evidence.service;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.Resource;

import java.util.Objects;
import java.util.UUID;

public interface EvidenceStorage {

    /**
     * 사건 id 폴더 아래에 저장한다. 사건별로 S3에서 서류를 찾고 정리하기 쉽게 하려는 것이다.
     * 사건번호는 제출 때 매겨 업로드 시점엔 없으므로, 처음부터 바뀌지 않는 사건 id를 폴더로 쓴다.
     * 제출 때 옮기지 않고 올릴 때부터 넣는 이유는, 복사 후 삭제 도중 실패하거나
     * 읽는 중에 위치가 바뀌는 위험을 없애기 위해서다.
     */
    StoredEvidence store(Long incidentId, MultipartFile file);

    /** 서버가 만든 파일(마스킹 사본)을 저장하고 저장 키를 돌려준다. 키 규칙과 폴더는 store와 같다. */
    String storeBytes(Long incidentId, byte[] content, String contentType);

    /** 저장 키 규칙의 단일 출처. S3와 로컬 구현이 같이 쓴다. */
    static String newStorageKey(Long incidentId) {
        Objects.requireNonNull(incidentId, "incidentId must not be null.");
        return "incidents/" + incidentId + "/" + UUID.randomUUID();
    }

    Resource load(String storageKey);

    void delete(String storageKey);

    record StoredEvidence(String storageKey, String sha256, long sizeBytes) {
    }
}
