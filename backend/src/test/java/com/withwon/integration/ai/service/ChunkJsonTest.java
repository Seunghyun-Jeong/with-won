package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.MaskingStatus;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceLine;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// evidence_versions의 extracted_chunks, masked_chunks JSON 모양
class ChunkJsonTest {

    private static final JsonMapper JSON = new JsonMapper();

    @Test
    void 원문_fragment는_추출_방식과_추출한_줄_순서대로_seq_1부터_담는다() throws Exception {
        var result = new ReadResult(List.of(
                new ReadLine(1, new Bbox(0.1, 0.2, 0.3, 0.4), "김우리"),
                new ReadLine(2, new Bbox(0, 0, 1, 1), "010-2847-5931")), "PDF_TEXT", 0);

        JsonNode root = JSON.readTree(ChunkJson.extracted(result));

        assertThat(root.path("kind").stringValue()).isEqualTo("LINE");
        assertThat(root.path("reader").stringValue()).isEqualTo("PDF_TEXT");
        JsonNode first = root.path("fragments").get(0);
        assertThat(first.path("seq").intValue()).isEqualTo(1);
        assertThat(first.path("page").intValue()).isEqualTo(1);
        assertThat(first.path("bbox").path("w").doubleValue()).isEqualTo(0.3);
        assertThat(first.path("text").stringValue()).isEqualTo("김우리");
        assertThat(root.path("fragments").get(1).path("seq").intValue()).isEqualTo(2);
    }

    @Test
    void 마스킹된_fragment는_실패한_fragment를_null로_남기고_seq는_원문과_같다() throws Exception {
        String json = ChunkJson.masked(Arrays.asList("[피해자]", null, "11.18"));

        JsonNode fragments = JSON.readTree(json).path("fragments");

        assertThat(fragments).hasSize(3);
        assertThat(fragments.get(1).path("seq").intValue()).isEqualTo(2);
        assertThat(fragments.get(1).path("text").isNull()).isTrue();
        assertThat(ChunkJson.maskedTexts(json)).containsExactly("[피해자]", null, "11.18");
    }

    @Test
    void 마스킹_상태는_실패한_fragment_수로_정한다() {
        assertThat(ChunkJson.maskingStatus(Arrays.asList("a", "b"))).isEqualTo(MaskingStatus.DONE);
        assertThat(ChunkJson.maskingStatus(Arrays.asList("a", null))).isEqualTo(MaskingStatus.PARTIAL);
        assertThat(ChunkJson.maskingStatus(Arrays.asList(null, null))).isEqualTo(MaskingStatus.FAILED);
    }

    @Test
    void seq로_줄을_읽을_때_fragment의_seq_필드로_찾고_없는_seq는_뺀다() {
        String json = ChunkJson.extracted(new ReadResult(List.of(
                new ReadLine(1, new Bbox(0.1, 0.2, 0.3, 0.4), "김우리"),
                new ReadLine(2, new Bbox(0, 0, 1, 1), "010-2847-5931"),
                new ReadLine(2, new Bbox(0.5, 0.5, 0.2, 0.1), "11.18")), "PDF_TEXT", 0));

        var lines = ChunkJson.linesBySeq(json, List.of(3, 1, 9));

        assertThat(lines).extracting(EvidenceLine::seq).containsExactly(1, 3);
        assertThat(lines.get(1).page()).isEqualTo(2);
        assertThat(lines.get(1).bbox()).isEqualTo(new Bbox(0.5, 0.5, 0.2, 0.1));
        assertThat(lines.get(1).text()).isEqualTo("11.18");
    }

    @Test
    void fragment가_배열_순서와_다른_seq를_가져도_seq_필드를_따른다() {
        String json = """
                {"kind":"LINE","reader":"PDF_TEXT","fragments":[
                {"seq":15,"page":1,"bbox":{"x":0,"y":0,"w":1,"h":1},"text":"열다섯"},
                {"seq":2,"page":1,"bbox":{"x":0,"y":0,"w":1,"h":1},"text":"둘"}]}""";

        assertThat(ChunkJson.linesBySeq(json, List.of(2))).extracting(EvidenceLine::text).containsExactly("둘");
    }

    @Test
    void 아직_추출하지_않은_서류는_줄이_없다() {
        assertThat(ChunkJson.linesBySeq(null, List.of(1))).isEmpty();
    }
}
