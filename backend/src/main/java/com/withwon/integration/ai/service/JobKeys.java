package com.withwon.integration.ai.service;

import com.withwon.domain.ai.JobType;
import com.withwon.global.util.Hashes;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 작업 fingerprint(input_fingerprint)와 멱등성 키(request_key). 같은 키의 작업이 이미 있으면 새로 만들지 않아서,
 * 같은 자료를 같은 프롬프트로 다시 분석하지 않는다(직원-4 "같은 자료는 다시 분석하지 않는다").
 */
final class JobKeys {

    private JobKeys() {
    }

    /** AiEvidenceRepository.findPendingWithoutReadJob 쿼리도 이 앞부분으로 READ 작업을 찾는다. */
    static final String READ_KEY_PREFIX = JobType.READ.name() + ":";

    private static final String TIMELINE_KEY_PREFIX = JobType.TIMELINE.name() + ":";

    /** 추출 작업(READ)은 서류 버전마다 하나다. */
    static String readKey(long evidenceVersionId) {
        return READ_KEY_PREFIX + evidenceVersionId;
    }

    /** fileSha256은 evidence_versions.sha256이다. 같은 파일이면 같은 fingerprint다. */
    static String readFingerprint(String fileSha256) {
        return Hashes.sha256("READ\n" + fileSha256);
    }

    /**
     * 타임라인에 넣은 서류들(서류 버전 번호 -> 파일 sha256)과 프롬프트 버전으로 만든 fingerprint.
     * "번호:해시"를 정렬해서 이으므로 서류를 어떤 순서로 모았는지와 상관없다. 파일이나 프롬프트가 바뀌어야 달라진다.
     */
    static String timelineFingerprint(String promptVersion, Map<Long, String> fileSha256ByEvidenceVersionId) {
        String files = fileSha256ByEvidenceVersionId.entrySet().stream()
                .map(e -> e.getKey() + ":" + e.getValue()).sorted().collect(Collectors.joining("\n"));
        return Hashes.sha256("TIMELINE\n" + promptVersion + "\n" + files);
    }

    /** request_key는 100자 안이어야 한다(TIMELINE: + 사건 번호 + : + fingerprint 64자). */
    static String timelineKey(long incidentId, String fingerprint) {
        return TIMELINE_KEY_PREFIX + incidentId + ":" + fingerprint;
    }
}
