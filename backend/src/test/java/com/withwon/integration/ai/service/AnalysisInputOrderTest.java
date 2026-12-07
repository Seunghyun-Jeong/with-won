package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.withwon.domain.ai.JobType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 같은 서류 묶음은 업로드 순서와 상관없이 같은 LLM 입력과 같은 request_key를 만든다(DB 없이)
class AnalysisInputOrderTest {

    private static final String MODEL = "model-1";

    private static EvidenceVersion version(long id, String documentType, String sha256, String... maskedTexts) {
        EvidenceFile file = new EvidenceFile(null, documentType, true, true, "ACTIVE", "CUSTOMER");
        EvidenceVersion v = new EvidenceVersion(file, 1, "key" + id, "f" + id, "application/pdf", 1L, sha256, "ACTIVE", "PENDING");
        v.completeExtraction("{}", ChunkJson.masked(List.of(maskedTexts)));
        ReflectionTestUtils.setField(v, "id", id);
        return v;
    }

    /** 서류 종류가 여럿이고 같은 종류(EVIDENCE)가 둘인 묶음. ids가 업로드 순서다. */
    private static List<EvidenceVersion> bundle(long... ids) {
        List<EvidenceVersion> all = List.of(
                version(1, "EVIDENCE", "ccc", "문자 캡처 1", "문자 캡처 2"),
                version(2, "INCIDENT_CONFIRMATION", "bbb", "확인원 1"),
                version(3, "EVIDENCE", "aaa", "이체 캡처 1"),
                version(4, "RELIEF_APPLICATION", "ddd", "신청서 1", "신청서 2"));
        List<EvidenceVersion> ordered = new ArrayList<>();
        for (long id : ids) {
            ordered.add(all.get((int) id - 1));
        }
        return ordered;
    }

    private static List<String> llmInput(List<EvidenceVersion> uploadOrder) {
        AiJobService.EvidenceSelection selection = AiJobService.select(uploadOrder);
        var byId = uploadOrder.stream().collect(java.util.stream.Collectors.toMap(EvidenceVersion::getId, v -> v));
        var input = AiJobService.analysisInput(selection.evidenceVersionIds().stream().map(byId::get).toList(),
                selection.table(), 2026);
        List<String> lines = new ArrayList<>();
        input.fragments().forEach(f -> lines.add(f.id() + "|" + f.document() + "|" + f.maskedText()));
        return lines;
    }

    private static String requestKey(JobType type, List<EvidenceVersion> uploadOrder, String model) {
        String fingerprint = JobKeys.analysisFingerprint(type, "v1", model, AiJobService.ORDER_VERSION,
                AiJobService.select(uploadOrder).documentKeys());
        return JobKeys.analysisKey(type, 9, fingerprint);
    }

    @Test
    void 업로드_순서만_다른_같은_서류_묶음은_같은_LLM_입력과_서류_이름과_request_key를_만든다() {
        List<EvidenceVersion> first = bundle(1, 2, 3, 4);
        List<EvidenceVersion> second = bundle(4, 3, 2, 1);

        assertThat(llmInput(second)).isEqualTo(llmInput(first));
        assertThat(llmInput(first)).containsExactly(
                "1|INCIDENT_CONFIRMATION|확인원 1", "2|RELIEF_APPLICATION|신청서 1", "3|RELIEF_APPLICATION|신청서 2",
                "4|EVIDENCE 1|이체 캡처 1", "5|EVIDENCE 2|문자 캡처 1", "6|EVIDENCE 2|문자 캡처 2");
        assertThat(AiJobService.select(second).table()).extracting(r -> r.evidenceVersionId() + ":" + r.seq())
                .containsExactly("2:1", "4:1", "4:2", "3:1", "1:1", "1:2");
        for (JobType type : JobType.ANALYSIS_TYPES) {
            assertThat(requestKey(type, second, MODEL)).isEqualTo(requestKey(type, first, MODEL));
        }
    }

    @Test
    void 서류_종류나_파일이나_모델이_바뀌면_request_key가_달라진다() {
        String base = requestKey(JobType.TIMELINE, bundle(1, 2, 3, 4), MODEL);

        assertThat(requestKey(JobType.TIMELINE, bundle(1, 2, 3, 4), "model-2")).isNotEqualTo(base);
        assertThat(requestKey(JobType.TIMELINE, bundle(1, 2, 3), MODEL)).isNotEqualTo(base);
        List<EvidenceVersion> retyped = bundle(1, 2, 3, 4);
        ReflectionTestUtils.setField(retyped.get(2).getEvidenceFile(), "documentType", "PHOTO");
        assertThat(requestKey(JobType.TIMELINE, retyped, MODEL)).isNotEqualTo(base);
        List<EvidenceVersion> rehashed = bundle(1, 2, 3, 4);
        ReflectionTestUtils.setField(rehashed.get(2), "sha256", "zzz");
        assertThat(requestKey(JobType.TIMELINE, rehashed, MODEL)).isNotEqualTo(base);
    }

    @Test
    void 서류_종류가_목록에_없으면_조용히_넘기지_않고_예외를_던진다() {
        List<EvidenceVersion> unknown = List.of(version(1, "NOT_A_TYPE", "aaa", "글"));

        assertThatThrownBy(() -> AiJobService.select(unknown)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NOT_A_TYPE");
    }

    @Test
    void 분석_입력에서_신분증은_빠지고_documentKeys에도_없다() {
        List<EvidenceVersion> withIdCard = List.of(
                version(1, "ID_CARD", "aaa", "신분증 1"),
                version(2, "EVIDENCE", "bbb", "문자 캡처 1"),
                version(3, "INCIDENT_CONFIRMATION", "ccc", "확인원 1"));

        AiJobService.EvidenceSelection selection = AiJobService.analysisSelection(withIdCard);

        assertThat(selection.evidenceVersionIds()).containsExactly(3L, 2L);
        assertThat(selection.documentKeys()).containsExactly("INCIDENT_CONFIRMATION:ccc", "EVIDENCE:bbb");
        assertThat(selection.table()).extracting(r -> r.evidenceVersionId()).doesNotContain(1L);
        // 사전 점검과 분류가 쓰는 select는 신분증을 그대로 고른다
        assertThat(AiJobService.select(withIdCard).evidenceVersionIds()).contains(1L);
    }

    @Test
    void 신분증만_있으면_분석_입력은_비어_있다() {
        AiJobService.EvidenceSelection selection = AiJobService.analysisSelection(
                List.of(version(1, "ID_CARD", "aaa", "신분증 1")));

        assertThat(selection.evidenceVersionIds()).isEmpty();
        assertThat(selection.documentKeys()).isEmpty();
        assertThat(selection.table()).isEmpty();
    }
}
