package com.withwon.domain.ai;

/** evidence_versions.extraction_status. 마스킹 실패는 여기 넣지 않고 masked_chunks의 null로 드러낸다. */
public enum ExtractionStatus {
    PENDING, DONE, FAILED
}
