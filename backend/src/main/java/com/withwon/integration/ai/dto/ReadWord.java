package com.withwon.integration.ai.dto;

/** 줄 안의 단어 하나(CLOVA field, 전자 PDF는 띄어쓰기로 끊긴 글자 묶음)와 쪽 대비 위치. 마스킹 사본에서 가릴 곳을 찾는 데 쓴다. */
public record ReadWord(String text, Bbox bbox) {
}
