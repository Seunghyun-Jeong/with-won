package com.withwon.integration.ai.dto;

import jakarta.validation.constraints.NotNull;

/** 담당자가 입력한 근거 위치(EMP-09). chunkId는 서류 버전 extracted_chunks의 seq이다. */
public record EvidenceReference(@NotNull Long evidenceVersionId, @NotNull Integer chunkId) {
}
