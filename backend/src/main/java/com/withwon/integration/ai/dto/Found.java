package com.withwon.integration.ai.dto;

/**
 * 서류에서 뽑은 값 하나와 그 값이 시작하는 줄 번호(seq, 1부터. ReadService가 반환한 목록 순서 = fragment seq).
 * 값을 못 찾으면 이 객체 자체가 null이다(빈 값이나 0으로 채우지 않는다). 다음 단계(필수 칸 판정, 앱 입력과 비교)가 근거 줄을 가리키는 데 쓴다.
 * 여러 줄에 걸친 값(두 줄로 나뉜 일시 등)의 seq는 첫 줄이다.
 */
public record Found<T>(T value, int seq) {
}
