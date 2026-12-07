package com.withwon.integration.ai.dto;

import java.time.LocalDate;

/**
 * 신분증의 OCR 줄에서 뽑은 성명, 생년월일, 발급일. 못 찾은 값은 null이다(FormFieldExtractor.idCard).
 * 생년월일은 주민등록번호에서 계산한 값이고 주민번호 자체는 담지 않는다.
 */
public record IdCardFields(Found<String> name, Found<LocalDate> birthDate, Found<LocalDate> issueDate) {
}
