package com.withwon.integration.ai.service;

import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.dto.SimilarResult.CaseComparison;
import com.withwon.integration.ai.dto.SimilarResult.SentenceRef;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 현재 사건과 비슷한 사건 상위 3건의 공통점과 차이점을 근거와 함께 쓴다. 근거는 두 사건의 저장된 요약 문장이다.
 * 점수와 배상비율, 결정은 코드가 정한 값이라 LLM은 쓰지 않는다. 결정은 사람이 한다.
 *
 * <p>입력은 원본 서류 fragment가 아니라 요약 문장이다. 비교 대상이 사건 4개라 원본을 모두 보내면 입력이 몇 배로 늘고,
 * 요약은 이미 근거 검증과 가명 라벨 단계를 거친 글이기 때문이다. 요약 문장의 가명 라벨은 사건마다 따로 매겨져 같은 [피해자]도 사건마다 다른 사람이라
 * 프롬프트에 밝히고, 라벨을 실제 값으로 연결하지 않는다(사건마다 매핑 테이블이 달라 연결하면 다른 사건의 값을 붙일 수 있다).
 * 요약 문장을 번호 마스킹에 통과시키는 일은 호출하는 쪽(작업 큐)이 한다. 마스킹에 실패한 문장(null)은 보내지 않는다.
 */
@Service
public class SimilarCaseService {

    public static final String PROMPT_VERSION = "similar-v1";
    private static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 입력의 현재 사건과 참고 사례들은 각각 요약 문장으로 주어진다.
            참고 사례마다 현재 사건과의 공통점과 차이점을 근거와 함께 써라.
            - 조각은 사건별로 묶여 있고 각 줄 앞의 #숫자가 조각 ID다. 조각은 사건 요약 문장이다.
            - [피해자], [받은계좌1] 같은 대괄호는 사람과 계좌를 바꾼 이름표다. 이름표는 사건마다 따로 매겨서, 서로 다른 사건의 같은 이름표는 서로 다른 사람이나 계좌다. 이름표를 그대로 쓰되 다른 사건의 이름표와 같은 사람으로 보지 마라.
            - 근거는 조각 ID와, 그 조각 글에서 그대로 옮긴 짧은 인용문으로 대라. 글자를 고치지 마라. 공통점과 차이점 문장은 양쪽 사건의 조각을 함께 근거로 대라.
            - 태그와 참고 사례의 결정은 입력 앞에 있다. 결정은 이미 내려진 사실로만 참고하고, 현재 사건의 결과를 예측하거나 추천하지 마라.
            - 유사도 점수와 배상비율은 시스템이 따로 계산한다. 점수나 비율을 쓰거나 만들지 마라.
            - 금액은 근거에 적힌 그대로 옮겨라. 금액을 더하지 마라.
            - 과실이나 배상 여부 같은 판단은 쓰지 마라. 판단은 담당자가 한다.
            - 사례마다 공통점과 차이점은 각각 0~3개이고, 문장 하나는 한 가지만 쓴다. 근거가 없는 것은 쓰지 마라.
            JSON 하나로만 답하라:
            {"cases": [{"caseNo": 1, "commonPoints": [{"text": "공통점", "evidence": [{"fragmentId": 1, "quote": "조각 글에서 옮긴 부분"}]}],
              "differences": [{"text": "차이점", "evidence": [{"fragmentId": 2, "quote": "조각 글에서 옮긴 부분"}]}]}]}""";

    private static final String ITEM = """
            {"type": "object", "additionalProperties": false, "required": ["text", "evidence"],
               "properties": {"text": {"type": "string"}, "evidence": %s}}""".formatted(LlmTask.EVIDENCE_SCHEMA);

    /**
     * LLM에 보낼 사건 하나. tagNames는 태그의 한국어 이름, decision은 참고 사례의 결정 문장(현재 사건은 null),
     * sentences는 번호 마스킹을 거친 요약 문장이고 마스킹에 실패한 문장은 null이다.
     */
    public record Subject(List<String> tagNames, String decision, List<String> sentences) {
    }

    private final LlmClient llm;

    public SimilarCaseService(LlmClient llm) {
        this.llm = llm;
    }

    /** 프롬프트에 넣는 참고 사례의 결정 문장. 비율은 가정 규칙으로 만든 과거 값이라 추천이 아니라 결정으로만 쓴다. */
    public static String decisionText(CaseDecision decision) {
        return switch (decision.kind()) {
            case APPROVED -> "승인, 배상비율 " + decision.rate().stripTrailingZeros().toPlainString() + "%";
            case REJECTED -> decision.rejectKind() == null ? "반려"
                    : decision.rejectKind() == CaseDecision.RejectKind.EXCLUDED ? "반려(제외 사유)" : "반려(중과실)";
        };
    }

    /** 사례 번호는 cases의 순서(1부터)다. */
    public SimilarResult compare(Subject current, List<Subject> cases) {
        List<EvidenceFragment> fragments = new ArrayList<>();
        List<SentenceRef> refs = new ArrayList<>();
        StringBuilder preface = new StringBuilder();
        append(0, current, fragments, refs, preface);
        for (int i = 0; i < cases.size(); i++) {
            append(i + 1, cases.get(i), fragments, refs, preface);
        }
        LlmTask.Run run = new LlmTask(llm, SYSTEM, schema(cases.size()), PROMPT_VERSION, root -> shapeErrors(root, cases.size()))
                .run(preface.append('\n').toString(), fragments, List.of());
        if (run.answer() == null) {
            return new SimilarResult(null, null, run.failure(), run.calls());
        }
        List<CaseComparison> result = run.answer().path("cases").valueStream()
                .map(c -> new CaseComparison(c.path("caseNo").intValue(), points(run, c, "commonPoints"), points(run, c, "differences")))
                .sorted((a, b) -> Integer.compare(a.caseNo(), b.caseNo()))
                .toList();
        return new SimilarResult(result, refs, null, run.calls());
    }

    private static void append(int caseNo, Subject subject, List<EvidenceFragment> fragments, List<SentenceRef> refs,
            StringBuilder preface) {
        preface.append("## ").append(caseNo == 0 ? "현재 사건" : "참고 사례 " + caseNo).append('\n');
        if (subject.decision() != null) {
            preface.append("참고 사례의 결정: ").append(subject.decision()).append('\n');
        }
        preface.append("태그: ").append(subject.tagNames().isEmpty() ? "없음" : String.join(", ", subject.tagNames())).append("\n\n");
        String document = caseNo == 0 ? "현재 사건 요약" : "사례 " + caseNo + " 요약";
        for (int i = 0; i < subject.sentences().size(); i++) {
            String text = subject.sentences().get(i);
            if (text != null) {
                refs.add(new SentenceRef(caseNo, i + 1));
                fragments.add(new EvidenceFragment(refs.size(), document, null, null, text));
            }
        }
    }

    private static List<FindingText> points(LlmTask.Run run, JsonNode caseNode, String field) {
        return caseNode.path(field).valueStream().map(p -> run.check(p, "text")).toList();
    }

    private static String schema(int caseCount) {
        List<String> numbers = IntStream.rangeClosed(1, caseCount).mapToObj(Integer::toString).toList();
        return """
                {"type": "object", "additionalProperties": false, "required": ["cases"],
                 "properties": {"cases": {"type": "array", "items": {
                   "type": "object", "additionalProperties": false, "required": ["caseNo", "commonPoints", "differences"],
                   "properties": {"caseNo": {"type": "integer", "enum": [%s]},
                     "commonPoints": {"type": "array", "items": %2$s}, "differences": {"type": "array", "items": %2$s}}}}}}"""
                .formatted(String.join(", ", numbers), ITEM);
    }

    private static List<String> shapeErrors(JsonNode root, int caseCount) {
        List<String> errors = new ArrayList<>();
        if (!root.path("cases").isArray()) {
            errors.add("cases 배열이 없음");
            return errors;
        }
        List<JsonNode> cases = root.path("cases").valueStream().toList();
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            JsonNode no = cases.get(i).path("caseNo");
            if (!no.isIntegralNumber() || no.intValue() < 1 || no.intValue() > caseCount) {
                errors.add("cases[" + i + "].caseNo " + no + "는 1~" + caseCount + " 사이 정수여야 함");
            } else if (seen.contains(no.intValue())) {
                errors.add("cases[" + i + "].caseNo " + no + "가 두 번 나옴");
            } else {
                seen.add(no.intValue());
            }
            for (String field : List.of("commonPoints", "differences")) {
                JsonNode items = cases.get(i).path(field);
                if (!items.isArray()) {
                    errors.add("cases[" + i + "]." + field + " 배열이 없음");
                    continue;
                }
                List<JsonNode> list = items.valueStream().toList();
                for (int j = 0; j < list.size(); j++) {
                    LlmTask.itemErrors(list.get(j), "text", "cases[" + i + "]." + field + "[" + j + "]", errors);
                }
            }
        }
        for (int n = 1; n <= caseCount; n++) {
            if (!seen.contains(n)) {
                errors.add("caseNo " + n + "가 없음");
            }
        }
        return errors;
    }
}
