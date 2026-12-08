package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.withwon.global.seed.PastCases;
import com.withwon.global.seed.PastCases.PastCase;
import com.withwon.integration.ai.TestFiles;
import com.withwon.integration.ai.client.ClaudeLlmClient;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CheckItems;
import com.withwon.integration.ai.dto.SimilarFacts;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.dto.SimilarScore;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

// 비슷한 사례 AI 고르기를 진짜 Claude로 한 번 돌려 본다(./gradlew llmTest --tests '*PastCaseSimilarRun', 호출 1번).
// DB 없이 cases.json(수법 fraudType, 결정과 비율, 판정 faults/incidentExclusions와 거래별 exclusions)과 ai/PCnn.json(저장된 요약 문장과 태깅 결과)으로
// 현재 사건 PC21(결정이 난 사건이지만 진행 중인 사건으로 본다)과 나머지 24건을 만들고, 운영과 같은 점수기(SimilarScorer)로 후보 10건을 추려
// SimilarCaseService.compare를 한 번 부른다. 요약 문장 마스킹은 작업 큐와 같은 MaskService.maskSummary를 쓴다.
// 결과는 build/llm-similar-pc21/: candidates.json(후보와 점수), picks.json(고른 사례와 이유, 차이점, 근거 상태), call.json(보낸 입력과 응답 원본),
// report.txt(요약과 토큰 수). 토큰 수는 LlmReply에 없어서 ClaudeLlmClient 로그를 붙잡아 읽는다.
@Tag("llm")
class PastCaseSimilarRun {

    private static final String CURRENT_ID = "PC21";
    private static final Path AI_DIR = Path.of("src/main/resources/seed/past-cases/ai");
    private static final Path OUT = Path.of("build/llm-similar-pc21");
    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    /** 후보가 될 수 있는 결정 난 사건 하나. facts는 점수에 쓰는 값이고 sentences는 마스킹 전 요약 문장이다. */
    private record Loaded(PastCase source, SimilarFacts facts, CaseDecision decision, List<String> sentences) {
        long id() {
            return source.number();
        }
    }

    @Test
    void PC21의_비슷한_사례를_진짜_Claude로_고른다() throws Exception {
        String key = TestFiles.env().getProperty("ANTHROPIC_API_KEY");
        assumeTrue(key != null && !key.isBlank(), ".env에 ANTHROPIC_API_KEY가 없어 건너뜀");
        Files.createDirectories(OUT);

        List<PastCase> cases = PastCases.load().cases();
        Loaded current = load(cases.stream().filter(c -> c.id().equals(CURRENT_ID)).findFirst().orElseThrow());
        List<Loaded> others = new ArrayList<>();
        for (PastCase c : cases) {
            if (!c.id().equals(CURRENT_ID)) {
                others.add(load(c));
            }
        }

        Map<Long, Loaded> byId = others.stream().collect(Collectors.toMap(Loaded::id, Function.identity()));
        Map<Long, SimilarScore> scores = new LinkedHashMap<>();
        others.forEach(o -> scores.put(o.id(), SimilarScorer.score(current.facts(), o.facts())));
        List<Loaded> candidates = SimilarScorer.select(others.stream().map(o -> new SimilarScorer.Ranked(o.id(),
                        o.decision().kind() == CaseDecision.Kind.APPROVED, scores.get(o.id()).total())).toList())
                .stream().map(r -> byId.get(r.incidentId())).toList();
        Files.writeString(OUT.resolve("candidates.json"), JSON.writeValueAsString(candidateRows(candidates, scores)));

        SimilarCaseService service = new SimilarCaseService(new ClaudeLlmClient(key));
        MaskService masker = new MaskService();
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        Logger claudeLog = (Logger) LoggerFactory.getLogger(ClaudeLlmClient.class);
        claudeLog.addAppender(logs);
        SimilarResult result;
        try {
            result = service.compare(subject(current, null, masker),
                    candidates.stream().map(c -> subject(c, c.decision(), masker)).toList());
        } finally {
            claudeLog.detachAppender(logs);
        }

        Files.writeString(OUT.resolve("call.json"), JSON.writeValueAsString(result.calls().stream().map(call -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("model", call.model());
            row.put("promptVersion", call.promptVersion());
            row.put("input", call.input());
            row.put("output", call.output());
            return row;
        }).toList()));
        String tokens = logs.list.stream().map(ILoggingEvent::getFormattedMessage).filter(m -> m.contains("토큰"))
                .collect(Collectors.joining("\n"));
        Files.writeString(OUT.resolve("report.txt"), report(candidates, scores, result, tokens));
        System.out.println(Files.readString(OUT.resolve("report.txt")));

        assertThat(result.failure()).as("호출이나 형식 오류").isNull();
        Files.writeString(OUT.resolve("picks.json"), JSON.writeValueAsString(pickRows(result, candidates)));
    }

    private static Loaded load(PastCase c) throws Exception {
        JsonNode file = JSON.readTree(Files.readString(AI_DIR.resolve(c.id() + ".json")));
        String summary = analysis(file, "SUMMARY");
        String tagging = analysis(file, "TAGGING");
        Set<String> items = new TreeSet<>(c.review().faults());
        items.addAll(c.review().incidentExclusions());
        c.transactions().forEach(t -> items.addAll(t.exclusions()));
        BigDecimal damage = c.transactions().stream().map(t -> BigDecimal.valueOf(t.amount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Loaded(c, new SimilarFacts(items, AnalysisRows.tagCodes(tagging), c.fraudType(), damage), decision(c),
                AnalysisRows.summaryTexts(summary));
    }

    /** AI 결과 파일의 aiAnalysisVersions에서 type 결과의 analysis_data를 JSON 글로 꺼낸다(AnalysisRows가 읽는 저장 모양 그대로). */
    private static String analysis(JsonNode file, String type) {
        return file.path("aiAnalysisVersions").valueStream().map(v -> v.path("analysis_data"))
                .filter(a -> type.equals(a.path("type").stringValue())).findFirst()
                .map(JSON::writeValueAsString).orElseThrow(() -> new IllegalStateException(file.path("caseId").stringValue() + "에 " + type + " 결과가 없음"));
    }

    private static CaseDecision decision(PastCase c) {
        var review = c.review();
        if ("APPROVE".equals(review.decision())) {
            return new CaseDecision(CaseDecision.Kind.APPROVED, BigDecimal.valueOf(review.rate()),
                    BigDecimal.valueOf(review.calculation().compensationAmount()), null);
        }
        return new CaseDecision(CaseDecision.Kind.REJECTED, null, null,
                review.rejectKind() == null ? null : CaseDecision.RejectKind.valueOf(review.rejectKind()));
    }

    private static SimilarCaseService.Subject subject(Loaded c, CaseDecision decision, MaskService masker) {
        return new SimilarCaseService.Subject(c.facts().fraudType().label(),
                c.facts().tagCodes().stream().sorted().map(CheckItems::nameOf).toList(),
                c.facts().itemCodes().stream().sorted().map(CheckItems::nameOf).toList(), decision, masker.maskSummary(c.sentences()));
    }

    private static List<Map<String, Object>> candidateRows(List<Loaded> candidates, Map<Long, SimilarScore> scores) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            Loaded c = candidates.get(i);
            SimilarScore s = scores.get(c.id());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("caseNo", i + 1);
            row.put("caseId", c.source().id());
            row.put("decision", SimilarCaseService.decisionText(c.decision()));
            row.put("score", s.total());
            row.put("itemScore", s.items().score());
            row.put("tagScore", s.tag().score());
            row.put("fraudScore", s.fraud().score());
            row.put("damageScore", s.damage().score());
            row.put("fraudType", c.source().fraudType());
            row.put("itemCodes", c.facts().itemCodes());
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> pickRows(SimilarResult result, List<Loaded> candidates) {
        return result.picks().stream().map(p -> {
            Loaded c = candidates.get(p.caseNo() - 1);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("caseNo", p.caseNo());
            row.put("caseId", c.source().id());
            row.put("decision", SimilarCaseService.decisionText(c.decision()));
            row.put("contrast", p.contrast());
            row.put("reason", p.reason().displayText());
            row.put("reasonStatus", p.reason().status());
            row.put("differences", p.differences().stream().map(d -> d.displayText() + " [" + d.status() + "]").toList());
            return row;
        }).toList();
    }

    private static String report(List<Loaded> candidates, Map<Long, SimilarScore> scores, SimilarResult result, String tokens) {
        StringBuilder sb = new StringBuilder("현재 사건 " + CURRENT_ID + "\n후보 " + candidates.size() + "건\n번호\t사건\t점수\t결정\n");
        for (int i = 0; i < candidates.size(); i++) {
            Loaded c = candidates.get(i);
            sb.append("%d\t%s\t%d\t%s%n".formatted(i + 1, c.source().id(), scores.get(c.id()).total(), SimilarCaseService.decisionText(c.decision())));
        }
        sb.append("\n호출 ").append(result.calls().size()).append("번, 입력 글자 ")
                .append(result.calls().stream().mapToInt(c -> c.input().length()).sum()).append(", 출력 글자 ")
                .append(result.calls().stream().mapToInt(c -> c.output() == null ? 0 : c.output().length()).sum()).append('\n');
        sb.append(tokens.isEmpty() ? "토큰 수: 로그를 읽지 못함(ClaudeLlmClient 로그 확인)\n" : "토큰 수(ClaudeLlmClient 로그)\n" + tokens + "\n");
        if (result.failure() != null) {
            sb.append("실패: ").append(result.failure().message()).append('\n');
        } else {
            sb.append("\n고른 사례\n");
            result.picks().forEach(p -> sb.append("후보 %d(%s)%s [%s] %s%n".formatted(p.caseNo(), candidates.get(p.caseNo() - 1).source().id(),
                    p.contrast() ? " 결정이 갈린 사례" : "", p.reason().status(), p.reason().displayText())));
        }
        return sb.toString();
    }
}
