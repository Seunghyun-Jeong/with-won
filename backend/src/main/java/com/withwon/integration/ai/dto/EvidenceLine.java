package com.withwon.integration.ai.dto;

/** 직원 화면이 원본에서 근거 줄을 강조하려고 읽는 한 줄. seq는 extracted_chunks fragment의 seq(저장 키)다. */
public record EvidenceLine(int seq, int page, Bbox bbox, String text) {
}
