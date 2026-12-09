package com.withwon.integration.ai.dto;

import java.util.List;

/**
 * 서류에서 추출한 한 줄. fragment 표의 kind=LINE 한 행이 되고, seq는 ReadService가 반환한 목록 순서(1부터)다.
 * page는 1부터 센다. words는 방금 읽은 줄에만 있고 DB(extracted_chunks)에는 저장하지 않으므로 거기서 읽어 온 줄은 빈 목록이다.
 */
public record ReadLine(int page, Bbox bbox, String text, List<ReadWord> words) {

    public ReadLine(int page, Bbox bbox, String text) {
        this(page, bbox, text, List.of());
    }
}
