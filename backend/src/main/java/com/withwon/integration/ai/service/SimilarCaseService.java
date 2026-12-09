package com.withwon.integration.ai.service;

import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.dto.SimilarResult.Pick;
import com.withwon.integration.ai.dto.SimilarResult.SentenceRef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 코드가 넓게 추린 후보(점수 순 상위 10건 안팎) 중에서 현재 사건과 흐름과 과실이 가장 비슷한 3~5건을 고르고, 고른 이유와 현재 사건과 다른 점을
 * 근거와 함께 쓴다. 후보에 지급과 반려가 둘 다 있으면 "비슷한데 결정이 갈린 사례"를 1건 표시한다(contrast).
 * 점수 계산과 후보 추리기는 코드({@link SimilarScorer})가 하고, 이 서비스는 후보 안에서 고르고 설명하는 정리만 한다.
 * 점수, 배상비율, 현재 사건의 결과 예측이나 추천은 LLM이 쓰지 않는다. 결정은 사람이 한다. 결정은 이미 내려진 사실로만 입력에 둔다.
 *
 * <p>입력은 원본 서류 fragment가 아니라 요약 문장이다. 비교 대상이 사건 11개라 원본을 모두 보내면 입력이 몇 배로 늘고,
 * 요약은 이미 근거 검증과 가명 라벨 단계를 거친 글이기 때문이다. 요약 문장의 가명 라벨은 사건마다 따로 매겨져 같은 [피해자]도 사건마다 다른 사람이라
 * 프롬프트에 밝히고, 라벨을 실제 값으로 연결하지 않는다(사건마다 매핑 테이블이 달라 연결하면 다른 사건의 값을 붙일 수 있다).
 * 요약 문장을 번호 마스킹에 통과시키는 일은 호출하는 쪽(작업 큐)이 한다. 마스킹에 실패한 문장(null)은 보내지 않는다.
 */
@Service
public class SimilarCaseService {

    public static final String PROMPT_VERSION = "similar-v3";
    /** 고르는 수. 후보가 {@value #MIN_PICKS}건보다 적으면 후보 전부를 고른다. */
    static final int MIN_PICKS = 3;
    static final int MAX_PICKS = 5;
    static final int MAX_DIFFERENCES = 3;
    private static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 입력에는 현재 사건과 후보 사례들이 있고, 각각 수법, 태그, 해당 항목(해당으로 판정된 과실과 제외 사유), 요약 문장이 주어진다. 후보 사례에는 이미 내려진 결정도 있다.
            후보 중에서 사기가 진행된 흐름과 피해자의 행동, 과실이 현재 사건과 가장 비슷한 사례를 3~5건 골라라. 후보가 3건보다 적으면 후보 전부를 골라라.
            - 후보 번호(caseNo)는 입력의 "후보 N"의 N이다. 같은 후보를 두 번 고르지 마라.
            - 수법, 태그, 해당 항목은 겹치는 정도를 알려 주는 참고 값이다. 흐름이 다르면 겹쳐도 고르지 말고, 겹침이 적어도 흐름이 같으면 골라라.
            - 후보에 지급과 반려가 둘 다 있으면, 고른 사례 중 흐름은 현재 사건과 비슷한데 결정이 갈린 사례를 정확히 1건 contrast를 true로 하라. 나머지는 false다. 고른 사례의 결정이 모두 같으면 안 된다. 후보의 결정이 한 종류뿐이면 contrast는 모두 false다.
            - 사례마다 reason에 현재 사건과 그 사례에 공통으로 있는 사실만 구체적으로 쓰고, differences에 현재 사건과 다른 점을 0~3개 써라. 예: "두 사건 모두 검사를 사칭했습니다. 피해자가 안내받은 계좌로 직접 이체했습니다." contrast 사례는 결정이 갈렸을 수 있는 이유가 되는 차이를 differences에 쓰되, 문장에는 사실의 차이만 쓴다. 문장 하나는 한 가지만 쓴다.
            - "두 사건 모두"는 reason의 첫 문장에만 쓰고, 이어지는 문장은 그 말 없이 사실부터 써라.
            - "비슷하다", "유사하다", "같다", "닮았다", "가깝다"처럼 견주어 평가하는 말로 문장을 맺지 마라.
            - 결정(승인, 반려)이나 결정이 갈렸다는 말은 reason과 differences에 쓰지 마라. 그것은 contrast로만 표시한다.
            - 문장에 후보 번호("후보 1")를 쓰지 마라. 그 사례는 "이 사례", 현재 사건은 "현재 사건"이라고 써라.
            - reason과 differences는 모두 "~했습니다", "~입니다"로 끝나는 높임말로 써라.
            - 조각은 사건별로 묶여 있고 각 줄 앞의 #숫자가 조각 ID다. 조각은 사건 요약 문장이다. reason과 differences는 모두 근거가 있어야 하고, 근거 없는 것은 쓰지 마라.
            - [피해자], [받은계좌1] 같은 대괄호는 사람과 계좌를 바꾼 이름표다. 이름표는 사건마다 따로 매겨서, 서로 다른 사건의 같은 이름표는 서로 다른 사람이나 계좌다. 이름표를 그대로 쓰되 다른 사건의 이름표와 같은 사람으로 보지 마라.
            - 근거는 조각 ID와, 그 조각 글에서 그대로 옮긴 짧은 인용문으로 대라. 글자를 고치지 마라. 현재 사건과 후보를 견주는 문장은 양쪽 사건의 조각을 함께 근거로 대라.
            - 후보의 결정은 이미 내려진 사실로만 참고하고, 현재 사건의 결과를 예측하거나 추천하지 마라.
            - 유사도 점수와 배상비율은 쓰거나 만들지 마라. 금액은 근거에 적힌 그대로 옮기고 더하지 마라.
            - 과실이나 배상 여부 같은 판단은 쓰지 마라. 판단은 담당자가 한다.
            JSON 하나로만 답하라:
            {"picks": [{"caseNo": 1, "contrast": false, "reason": {"text": "고른 이유", "evidence": [{"fragmentId": 1, "quote": "조각 글에서 옮긴 부분"}]},
              "differences": [{"text": "현재 사건과 다른 점", "evidence": [{"fragmentId": 2, "quote": "조각 글에서 옮긴 부분"}]}]}]}""";

    private static final String ITEM = """
            {"type": "object", "additionalProperties": false, "required": ["text", "evidence"],
               "properties": {"text": {"type": "string"}, "evidence": %s}}""".formatted(LlmTask.EVIDENCE_SCHEMA);

    /**
     * LLM에 보낼 사건 하나. fraudType은 수법 이름(결과가 없으면 null), tagNames는 태그, itemNames는 해당 항목의 한국어 이름,
     * decision은 후보의 결정(현재 사건은 null), sentences는 번호 마스킹을 거친 요약 문장이고 마스킹에 실패한 문장은 null이다.
     */
    public record Subject(String fraudType, List<String> tagNames, List<String> itemNames, CaseDecision decision,
            List<String> sentences) {
    }

    private final LlmClient llm;

    public SimilarCaseService(LlmClient llm) {
        this.llm = llm;
    }

    /** 프롬프트에 넣는 후보의 결정 문장. 비율은 가정 규칙으로 만든 과거 값이라 추천이 아니라 결정으로만 쓴다. */
    public static String decisionText(CaseDecision decision) {
        return switch (decision.kind()) {
            case APPROVED -> "승인, 배상비율 " + decision.rate().stripTrailingZeros().toPlainString() + "%";
            case REJECTED -> decision.rejectKind() == null ? "반려"
                    : decision.rejectKind() == CaseDecision.RejectKind.EXCLUDED ? "반려(제외 사유)" : "반려(중과실)";
        };
    }

    /** 후보 번호는 candidates의 순서(1부터)다. */
    public SimilarResult compare(Subject current, List<Subject> candidates) {
        List<EvidenceFragment> fragments = new ArrayList<>();
        List<SentenceRef> refs = new ArrayList<>();
        StringBuilder preface = new StringBuilder();
        append(0, current, fragments, refs, preface);
        for (int i = 0; i < candidates.size(); i++) {
            append(i + 1, candidates.get(i), fragments, refs, preface);
        }
        List<CaseDecision.Kind> kinds = candidates.stream().map(c -> c.decision().kind()).toList();
        LlmTask.Run run = new LlmTask(llm, SYSTEM, schema(candidates.size()), PROMPT_VERSION, root -> shapeErrors(root, kinds))
                .run(preface.append('\n').toString(), fragments, List.of());
        if (run.answer() == null) {
            return new SimilarResult(null, null, run.failure(), run.calls());
        }
        List<Pick> picks = run.answer().path("picks").valueStream()
                .map(p -> new Pick(p.path("caseNo").intValue(), p.path("contrast").booleanValue(), run.check(p.path("reason"), "text"),
                        p.path("differences").valueStream().map(d -> run.check(d, "text")).toList()))
                .sorted(Comparator.comparingInt(Pick::caseNo))
                .toList();
        return new SimilarResult(picks, refs, null, run.calls());
    }

    private static void append(int caseNo, Subject subject, List<EvidenceFragment> fragments, List<SentenceRef> refs,
            StringBuilder preface) {
        preface.append("## ").append(caseNo == 0 ? "현재 사건" : "후보 " + caseNo).append('\n');
        if (subject.decision() != null) {
            preface.append("결정: ").append(decisionText(subject.decision())).append('\n');
        }
        preface.append("수법: ").append(subject.fraudType() == null ? "모름" : subject.fraudType()).append('\n');
        preface.append("태그: ").append(names(subject.tagNames())).append('\n');
        preface.append("해당 항목: ").append(names(subject.itemNames())).append("\n\n");
        String document = caseNo == 0 ? "현재 사건 요약" : "후보 " + caseNo + " 요약";
        for (int i = 0; i < subject.sentences().size(); i++) {
            String text = subject.sentences().get(i);
            if (text != null) {
                refs.add(new SentenceRef(caseNo, i + 1));
                fragments.add(new EvidenceFragment(refs.size(), document, null, null, text));
            }
        }
    }

    private static String names(List<String> names) {
        return names.isEmpty() ? "없음" : String.join(", ", names);
    }

    private static String schema(int candidateCount) {
        List<String> numbers = IntStream.rangeClosed(1, candidateCount).mapToObj(Integer::toString).toList();
        return """
                {"type": "object", "additionalProperties": false, "required": ["picks"],
                 "properties": {"picks": {"type": "array", "items": {
                   "type": "object", "additionalProperties": false, "required": ["caseNo", "contrast", "reason", "differences"],
                   "properties": {"caseNo": {"type": "integer", "enum": [%s]}, "contrast": {"type": "boolean"},
                     "reason": %2$s, "differences": {"type": "array", "items": %2$s}}}}}}"""
                .formatted(String.join(", ", numbers), ITEM);
    }

    /** 후보별 결정 종류(kinds)로 contrast 규칙을 확인한다. 후보 번호는 kinds의 순서다. */
    private static List<String> shapeErrors(JsonNode root, List<CaseDecision.Kind> kinds) {
        List<String> errors = new ArrayList<>();
        if (!root.path("picks").isArray()) {
            errors.add("picks 배열이 없음");
            return errors;
        }
        int candidateCount = kinds.size();
        List<JsonNode> picks = root.path("picks").valueStream().toList();
        List<Integer> seen = new ArrayList<>();
        int contrasts = 0;
        for (int i = 0; i < picks.size(); i++) {
            JsonNode pick = picks.get(i);
            JsonNode no = pick.path("caseNo");
            if (!no.isIntegralNumber() || no.intValue() < 1 || no.intValue() > candidateCount) {
                errors.add("picks[" + i + "].caseNo " + no + "는 1~" + candidateCount + " 사이 정수여야 함");
            } else if (seen.contains(no.intValue())) {
                errors.add("picks[" + i + "].caseNo " + no + "가 두 번 나옴");
            } else {
                seen.add(no.intValue());
            }
            if (!pick.path("contrast").isBoolean()) {
                errors.add("picks[" + i + "].contrast는 true나 false여야 함");
            } else if (pick.path("contrast").booleanValue()) {
                contrasts++;
            }
            if (pick.path("reason").isObject()) {
                LlmTask.itemErrors(pick.path("reason"), "text", "picks[" + i + "].reason", errors);
            } else {
                errors.add("picks[" + i + "].reason이 없음");
            }
            JsonNode differences = pick.path("differences");
            if (!differences.isArray()) {
                errors.add("picks[" + i + "].differences 배열이 없음");
                continue;
            }
            List<JsonNode> list = differences.valueStream().toList();
            if (list.size() > MAX_DIFFERENCES) {
                errors.add("picks[" + i + "].differences는 " + MAX_DIFFERENCES + "개 이하여야 함");
            }
            for (int j = 0; j < list.size(); j++) {
                LlmTask.itemErrors(list.get(j), "text", "picks[" + i + "].differences[" + j + "]", errors);
            }
        }
        int min = Math.min(MIN_PICKS, candidateCount);
        int max = Math.min(MAX_PICKS, candidateCount);
        if (picks.size() < min || picks.size() > max) {
            errors.add("고른 사례는 " + (min == max ? min + "건" : min + "~" + max + "건") + "이어야 함(지금 " + picks.size() + "건)");
        }
        boolean hasApproved = kinds.contains(CaseDecision.Kind.APPROVED);
        boolean hasRejected = kinds.contains(CaseDecision.Kind.REJECTED);
        if (hasApproved && hasRejected) {
            if (contrasts != 1) {
                errors.add("후보에 지급과 반려가 둘 다 있으므로 contrast가 true인 사례는 정확히 1건이어야 함(지금 " + contrasts + "건)");
            }
            long pickedKinds = seen.stream().filter(n -> n >= 1 && n <= candidateCount).map(n -> kinds.get(n - 1)).distinct().count();
            if (pickedKinds < 2 && !seen.isEmpty()) {
                errors.add("고른 사례의 결정이 모두 같음. 지급과 반려가 둘 다 들어가야 함");
            }
        } else if (contrasts > 0) {
            errors.add("후보의 결정이 한 종류뿐이므로 contrast는 모두 false여야 함");
        }
        return errors;
    }
}
