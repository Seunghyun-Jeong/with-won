package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * ReadService.read의 결과. reader는 텍스트 추출 방식(PDF_TEXT, CLOVA_OCR)이고 ocrCalls는 CLOVA를 부른 횟수다(직원-10 호출 이력).
 */
public record ReadResult(List<ReadLine> lines, String reader, int ocrCalls) {
}
