package com.withwon.customer.evidence.service;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.Resource;

import java.util.UUID;
import java.util.regex.Pattern;

public interface EvidenceStorage {

    /**
     * folder(사건번호) 아래에 저장한다. 사건별로 S3에서 서류를 찾고 정리하기 쉽게 하려는 것이다.
     * 제출 때 옮기지 않고 올릴 때부터 넣는 이유는, 복사 후 삭제 도중 실패하거나
     * 읽는 중에 위치가 바뀌는 위험을 없애기 위해서다.
     */
    StoredEvidence store(String folder, MultipartFile file);

    /** 저장 키 규칙의 단일 출처. S3와 로컬 구현이 같이 쓴다. */
    static String newStorageKey(String folder) {
        if (folder == null || !SAFE_FOLDER.matcher(folder).matches()) {
            throw new IllegalArgumentException("Evidence folder must be letters, digits or hyphen only.");
        }
        return folder + "/" + UUID.randomUUID();
    }

    Pattern SAFE_FOLDER = Pattern.compile("^[A-Za-z0-9-]+$");

    Resource load(String storageKey);

    void delete(String storageKey);

    record StoredEvidence(String storageKey, String sha256, long sizeBytes) {
    }
}
