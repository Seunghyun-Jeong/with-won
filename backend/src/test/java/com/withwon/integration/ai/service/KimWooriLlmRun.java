package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.withwon.integration.ai.TestFiles;
import com.withwon.integration.ai.client.ClaudeLlmClient;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.DocCheck;
import com.withwon.integration.ai.dto.DocCheckResult;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.LlmCall;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.SummaryResult;
import com.withwon.integration.ai.dto.TagResult;
import com.withwon.integration.ai.dto.TimelineEvent;
import com.withwon.integration.ai.dto.TimelineResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

// 진짜 Claude로 김우리 사건 타임라인, 요약, 자율배상 태깅, 서류 점검 요약을 만든다(돈이 드는 호출, ./gradlew llmTest로만. 하나만: --tests '*KimWooriLlmRun.김우리_사건_요약*').
// 네 작업 모두 같은 입력이다. 필수 서류(피해구제신청서, 확인원, 자율배상 신청서)와 선택 캡처를 넣는다. 신분증은 LLM에 보내지 않고, 같은 서류의 사진, 스캔본은 겹치므로 하나씩만 넣는다. 통화 녹취는 지금 넣지 않는다(KimWooriCase).
// 분류(직원-5)는 사건사고사실확인원 하나만 기타 증빙(EVIDENCE)처럼 서류 이름 없이 넣는다(build/llm-classify-kim-woori/).
// 결과는 build/llm-timeline-kim-woori/, build/llm-summary-kim-woori/, build/llm-tagging-kim-woori/, build/llm-doc-check-kim-woori/, build/llm-reanalysis-kim-woori/에 남기고, 토큰 수는 ClaudeLlmClient 로그로 본다.
@Tag("llm")
class KimWooriLlmRun {

    private static String key() throws IOException {
        String key = TestFiles.env().getProperty("ANTHROPIC_API_KEY");
        assumeTrue(key != null && !key.isBlank(), ".env에 ANTHROPIC_API_KEY가 없어 건너뜀");
        return key;
    }

    private static KimWooriCase kimWoori() throws IOException {
        return new KimWooriCase()
                .add("피해구제신청서", "01_피해구제신청서_전자.pdf.txt")
                .add("사건사고사실확인원", "02_사건사고사실확인원.pdf.txt")
                .add("문자캡처", "05_문자캡처.png.txt")
                .add("이체내역캡처", "06_이체내역캡처.png.txt")
                .addCompForm();
    }

    private static StringBuilder calls(LlmFailure failure, List<LlmCall> calls) {
        StringBuilder sb = new StringBuilder("실패: " + (failure == null ? null : failure.message()) + "\n");
        for (LlmCall c : calls) {
            sb.append("\n== 호출 ").append(c.provider()).append(' ').append(c.model()).append(' ').append(c.promptVersion())
                    .append("\n-- 보낸 텍스트\n").append(c.input()).append("\n-- 응답\n").append(c.output()).append('\n');
        }
        return sb;
    }

    private static void save(String dir, StringBuilder sb) throws IOException {
        Path out = Path.of("build", dir);
        Files.createDirectories(out);
        Files.writeString(out.resolve("result.txt"), sb.toString());
        System.out.println(sb);
    }

    private static void appendEvidence(StringBuilder sb, List<Evidence> evidence) {
        evidence.forEach(ev -> sb.append("\n    #").append(ev.fragmentId()).append(ev.verified() ? " O " : " X ").append(ev.quote()));
    }

    /** 요약, 태깅, 서류 점검이 같이 쓰는 finding 한 건 출력. prefix는 상태 뒤에 붙는 항목 코드 같은 것 */
    private static void appendFinding(StringBuilder sb, String prefix, FindingText f) {
        sb.append("\n[").append(f.status()).append("] ").append(prefix).append(f.displayText())
                .append(f.unknownLabels().isEmpty() ? "" : " 모르는 가명 라벨 " + f.unknownLabels())
                .append(f.unverifiedAmounts().isEmpty() ? "" : " 근거에 없는 금액 " + f.unverifiedAmounts());
        appendEvidence(sb, f.evidence());
    }

    @Test
    void 김우리_사건_타임라인을_진짜_Claude로_만든다() throws Exception {
        KimWooriCase kim = kimWoori();

        TimelineResult result = new TimelineService(new ClaudeLlmClient(key())).build(kim.fragments, kim.labels, 2026);

        StringBuilder sb = calls(result.failure(), result.calls());
        if (result.events() != null) {
            Map<EvidenceStatus, Long> counts = result.events().stream()
                    .collect(Collectors.groupingBy(TimelineEvent::status, Collectors.counting()));
            sb.append("\n== 항목 ").append(result.events().size()).append("개, 근거 상태 ").append(counts).append('\n');
            for (TimelineEvent e : result.events()) {
                sb.append("\n[").append(e.status()).append("] ").append(e.date()).append(' ').append(e.time())
                        .append(' ').append(e.displayWhat())
                        .append(e.unknownLabels().isEmpty() ? "" : " 모르는 가명 라벨 " + e.unknownLabels())
                        .append(e.unverifiedAmounts().isEmpty() ? "" : " 근거에 없는 금액 " + e.unverifiedAmounts());
                appendEvidence(sb, e.evidence());
            }
        }
        save("llm-timeline-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    // 담당자 재분석(직원-22). 요청문은 작업이 돌 때와 같이 보유 정보와 라벨 표로 마스킹한 뒤 서류 앞에 붙는다.
    @Test
    void 김우리_재분석_타임라인을_진짜_Claude로_만든다() throws Exception {
        KimWooriCase kim = kimWoori();
        String instruction = "김우리 씨가 사기범 전화를 받은 시각과 950만원을 보낸 시각을 사건사고사실확인원 기준으로 다시 확인하고, "
                + "문자로 받은 링크를 누른 항목을 빠뜨리지 말아 주세요. 사기범 번호는 010-9876-5432입니다.";
        String masked = new MaskService().maskInstruction(instruction, TestFiles.KIM_WOORI_KNOWN, kim.labels);
        assertThat(masked).as("요청문 마스킹").isNotNull();

        TimelineResult result = new TimelineService(new ClaudeLlmClient(key())).build(kim.fragments, kim.labels, 2026, masked);

        StringBuilder sb = new StringBuilder("== 마스킹된 요청문\n" + masked + "\n\n").append(calls(result.failure(), result.calls()));
        if (result.events() != null) {
            sb.append("\n== 항목 ").append(result.events().size()).append("개\n");
            for (TimelineEvent e : result.events()) {
                sb.append("\n[").append(e.status()).append("] ").append(e.date()).append(' ').append(e.time())
                        .append(' ').append(e.displayWhat())
                        .append(e.unknownLabels().isEmpty() ? "" : " 모르는 가명 라벨 " + e.unknownLabels())
                        .append(e.unverifiedAmounts().isEmpty() ? "" : " 근거에 없는 금액 " + e.unverifiedAmounts());
                appendEvidence(sb, e.evidence());
            }
        }
        save("llm-reanalysis-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    @Test
    void 김우리_사건_요약을_진짜_Claude로_만든다() throws Exception {
        KimWooriCase kim = kimWoori();

        SummaryResult result = new SummaryService(new ClaudeLlmClient(key())).summarize(kim.fragments, kim.labels);

        StringBuilder sb = calls(result.failure(), result.calls());
        if (result.sentences() != null) {
            for (String kind : List.of("요약", "확인 필요")) {
                List<FindingText> items = kind.equals("요약") ? result.sentences() : result.checks();
                Map<EvidenceStatus, Long> counts = items.stream()
                        .collect(Collectors.groupingBy(FindingText::status, Collectors.counting()));
                sb.append("\n== ").append(kind).append(' ').append(items.size()).append("개, 근거 상태 ").append(counts).append('\n');
                items.forEach(i -> appendFinding(sb, "", i));
            }
        }
        save("llm-summary-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    @Test
    void 김우리_자율배상_태깅을_진짜_Claude로_만든다() throws Exception {
        KimWooriCase kim = kimWoori();

        TagResult result = new TaggingService(new ClaudeLlmClient(key())).tag(CheckItems.TAG_TARGETS, kim.fragments, kim.labels);

        StringBuilder sb = calls(result.failure(), result.calls());
        if (result.tags() != null) {
            Map<EvidenceStatus, Long> counts = result.tags().stream()
                    .collect(Collectors.groupingBy(t -> t.finding().status(), Collectors.counting()));
            sb.append("\n== 태그 ").append(result.tags().size()).append("개, 근거 상태 ").append(counts)
                    .append("\n== 찾지 못한 항목 ").append(result.notFound()).append('\n');
            result.tags().forEach(t -> appendFinding(sb, t.itemCode() + " ", t.finding()));
        }
        save("llm-tagging-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    @Test
    void 김우리_서류_점검_요약을_진짜_Claude로_만든다() throws Exception {
        KimWooriCase kim = kimWoori();

        DocCheckResult result = new DocCheckService(new ClaudeLlmClient(key())).check(kim.fragments, kim.labels);

        StringBuilder sb = calls(result.failure(), result.calls());
        if (result.documents() != null) {
            for (DocCheck d : result.documents()) {
                sb.append("\n== ").append(d.document()).append(d.needsSupplement() ? " 보완 필요" : " 갖춤")
                        .append(" 이유 ").append(d.issues().size()).append("개\n");
                d.issues().forEach(i -> appendFinding(sb, "", i));
                sb.append('\n');
            }
        }
        save("llm-doc-check-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    // 종류가 정해지지 않은 기타 증빙 한 장: 서류 이름과 파일 이름 없이 확인원의 마스킹된 줄만 보낸다. 정답은 INCIDENT_CONFIRMATION다.
    @Test
    void 김우리_확인원을_기타_증빙으로_보고_분류를_진짜_Claude로_한다() throws Exception {
        KimWooriCase kim = new KimWooriCase().add(ClassifyService.DOCUMENT, "02_사건사고사실확인원.pdf.txt");

        ClassifyResult result = new ClassifyService(new ClaudeLlmClient(key())).classify(kim.fragments, kim.labels);

        StringBuilder sb = calls(result.failure(), result.calls());
        if (result.documentType() != null) {
            sb.append("\n== 분류 ").append(result.documentType());
            appendFinding(sb, "이유 ", result.reason());
            sb.append('\n');
        }
        save("llm-classify-kim-woori", sb);
        assertThat(result.failure()).isNull();
    }

    // 업로드 사전 점검의 필수 칸 확인(PrecheckFieldsService). 확인원에서 사건번호 줄만 고쳐 정규식이 못 찾게 하고 Claude가 칸 유무를 가르는지 본다.
    // 서식 제목 줄이 있어 분류는 부르지 않으니 호출은 한 번이다. 정규식은 "경찰서"와 번호 사이 공백이 없어도 찾으므로 하이픈 앞뒤 공백으로 끊는다.
    private static final String CASE_LINE = "사건 접수번호 서울한빛경찰서 2026-012874 (2026.11.18)";

    private static UploadPrecheckService.Checked precheckConfirmation(UnaryOperator<String> edit) throws Exception {
        Path file = KimWooriCase.OCR.resolve("02_사건사고사실확인원.pdf.txt");
        assumeTrue(Files.exists(file), "김우리 OCR 결과가 없어 건너뜀: " + file);
        List<ReadLine> lines = new ArrayList<>();
        for (String l : Files.readAllLines(file)) {
            if (l.isBlank()) {
                continue;
            }
            String[] p = l.split("\t", 3);
            double[] b = Stream.of(p[1].split(",")).mapToDouble(Double::parseDouble).toArray();
            String text = edit.apply(p[2]);
            if (text != null) {
                lines.add(new ReadLine(Integer.parseInt(p[0]), new Bbox(b[0], b[1], b[2], b[3]), text));
            }
        }
        assertThat(FormFieldExtractor.policeReport(lines).caseNumber()).as("정규식이 못 찾아야 LLM을 부른다").isNull();
        KimWooriCase kim = new KimWooriCase().addTexts(ClassifyService.DOCUMENT, lines.stream().map(ReadLine::text).toList());
        ClaudeLlmClient claude = new ClaudeLlmClient(key());
        var checked = new UploadPrecheckService(new ClassifyService(claude), new PrecheckFieldsService(claude)).check(
                DocumentType.INCIDENT_CONFIRMATION, lines, kim.fragments, kim.labels,
                new PrecheckAppInput("김우리", List.of(), List.of()));
        StringBuilder sb = new StringBuilder("== 판정 ").append(checked.verdict()).append('\n');
        for (LlmCall c : checked.calls()) {
            sb.append("\n== 호출 ").append(c.provider()).append(' ').append(c.model()).append(' ').append(c.promptVersion())
                    .append("\n-- 보낸 텍스트\n").append(c.input()).append("\n-- 응답\n").append(c.output()).append('\n');
        }
        save("llm-precheck-fields-kim-woori", sb);
        assertThat(checked.calls()).hasSize(1);
        return checked;
    }

    @Test
    void 김우리_확인원_사건번호를_정규식이_못_찾아도_Claude가_채워진_칸으로_확인하면_통과한다() throws Exception {
        var checked = precheckConfirmation(t -> t.equals(CASE_LINE) ? CASE_LINE.replace("2026-012874", "2026 - 012874") : t);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 김우리_확인원_사건번호_줄이_없으면_Claude가_빈_칸으로_답해_막는다() throws Exception {
        var checked = precheckConfirmation(t -> t.equals(CASE_LINE) ? null : t);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(checked.verdict().reasons().getFirst().message()).contains("사건번호");
    }
}
