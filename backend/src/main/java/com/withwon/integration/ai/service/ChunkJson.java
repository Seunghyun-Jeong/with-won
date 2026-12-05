package com.withwon.integration.ai.service;

import com.withwon.domain.ai.MaskingStatus;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceLine;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * evidence_versions의 extracted_chunks(원문 fragment)와 masked_chunks(마스킹된 fragment) JSON을 만들고 읽는다.
 * seq는 ReadService가 반환한 줄 순서(1부터)이고 두 JSON에서 같은 줄은 같은 seq다. 저장 키는 (서류 버전, seq)다.
 *
 * <p>masked_chunks에는 원문과 라벨의 실제 값을 넣지 않는다. LLM 입력은 이 컬럼만 읽어 만들기 때문에(AiJobService),
 * 원문이 LLM 쪽 코드로 갈 길이 구조적으로 없다. 마스킹에 실패한 줄은 text가 null이다.
 */
final class ChunkJson {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Fragment(int seq, int page, Bbox bbox, String text) {
    }

    private record Extracted(String kind, String reader, List<Fragment> fragments) {
    }

    private record MaskedFragment(int seq, String text) {
    }

    private record Masked(List<MaskedFragment> fragments) {
    }

    private ChunkJson() {
    }

    static String extracted(ReadResult result) {
        List<Fragment> fragments = new ArrayList<>();
        for (int i = 0; i < result.lines().size(); i++) {
            ReadLine line = result.lines().get(i);
            fragments.add(new Fragment(i + 1, line.page(), line.bbox(), line.text()));
        }
        return JSON.writeValueAsString(new Extracted("LINE", result.reader(), fragments));
    }

    /** texts는 원문 줄과 같은 순서이고 마스킹에 실패한 줄은 null이다. */
    static String masked(List<String> texts) {
        List<MaskedFragment> fragments = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            fragments.add(new MaskedFragment(i + 1, texts.get(i)));
        }
        return JSON.writeValueAsString(new Masked(fragments));
    }

    /** READ 작업의 masking_status: 모두 마스킹됐으면 DONE, 일부만 실패했으면 PARTIAL, 전부 실패했으면 FAILED */
    static MaskingStatus maskingStatus(List<String> texts) {
        long failed = texts.stream().filter(java.util.Objects::isNull).count();
        if (failed == 0) {
            return MaskingStatus.DONE;
        }
        return failed == texts.size() ? MaskingStatus.FAILED : MaskingStatus.PARTIAL;
    }

    /** extracted_chunks를 줄 순서(seq 1부터)의 ReadLine 목록으로 읽는다. */
    static List<ReadLine> extractedLines(String extractedChunks) {
        List<ReadLine> lines = new ArrayList<>();
        for (JsonNode fragment : JSON.readTree(extractedChunks).path("fragments")) {
            lines.add(new ReadLine(fragment.path("page").intValue(), JSON.treeToValue(fragment.path("bbox"), Bbox.class),
                    fragment.path("text").stringValue()));
        }
        return lines;
    }

    /**
     * seq에 해당하는 줄만 읽는다. fragment의 seq 필드로 찾고(배열 순서로 추측하지 않는다) 없는 seq는 뺀다.
     * 아직 추출하지 않은 서류(null)는 줄이 없다.
     */
    static List<EvidenceLine> linesBySeq(String extractedChunks, Collection<Integer> seqs) {
        if (extractedChunks == null) {
            return List.of();
        }
        List<EvidenceLine> lines = new ArrayList<>();
        for (JsonNode fragment : JSON.readTree(extractedChunks).path("fragments")) {
            int seq = fragment.path("seq").intValue();
            if (seqs.contains(seq)) {
                lines.add(new EvidenceLine(seq, fragment.path("page").intValue(),
                        JSON.treeToValue(fragment.path("bbox"), Bbox.class), fragment.path("text").stringValue()));
            }
        }
        return lines;
    }

    /** 원문 fragment(extracted_chunks)에 seq인 줄이 있는지. 아직 추출하지 않은 서류(null)는 줄이 없다. */
    static boolean hasSeq(String extractedChunks, int seq) {
        return extractedChunks != null && JSON.readTree(extractedChunks).path("fragments").valueStream()
                .anyMatch(f -> f.path("seq").intValue() == seq);
    }

    /** masked_chunks를 줄 순서(seq 1부터)의 텍스트 목록으로 읽는다. 마스킹에 실패한 줄은 null이다. */
    static List<String> maskedTexts(String maskedChunks) {
        List<String> texts = new ArrayList<>();
        for (JsonNode fragment : JSON.readTree(maskedChunks).path("fragments")) {
            texts.add(fragment.path("text").isNull() ? null : fragment.path("text").stringValue());
        }
        return texts;
    }
}
