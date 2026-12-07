package com.withwon.integration.ai.service;

import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.client.LlmRefusedException;
import com.withwon.integration.ai.client.TransientCallException;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.LlmCall;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.LlmReply;
import com.withwon.integration.ai.dto.MaskLabel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 마스킹된 근거 fragment로 LLM 작업 하나를 호출하는 공용 흐름이다. 타임라인, 요약, 태깅, 서류 점검이 같이 쓰고 작업마다 프롬프트, 응답 구조, 형식 검사만 다르다.
 *
 * <p>입력은 서류별로 묶은 텍스트다. 녹음은 발화가 수백 개라 fragment마다 JSON 객체로 보내면 같은 키가 반복돼 토큰이 몇 배로 는다.
 * fragment ID는 fragment.id 그대로 "#숫자"로 붙여 가명 라벨의 대괄호와 헷갈리지 않게 했다. 마스킹에 실패한 fragment(maskedText null)는 보내지 않는다.
 *
 * <p>실패는 두 층이다. 응답 전체의 JSON 구조가 틀리면 틀린 점을 붙여 {@value #FORMAT_RETRIES}번까지 재요청하고, 그래도 틀리면
 * 실패(FORMAT)로 반환한다(직원-8). 구조는 맞는데 항목의 근거나 가명 라벨이 틀리면 작업이 그 항목만 표시하고 남긴다
 * (직원-9 "근거 없음으로 표시"). LLM이 거절하면 같은 텍스트로 재요청해도 같으므로 바로 실패(REFUSED)로 반환한다.
 * 호출이 예외로 끝나면 그때까지의 호출 기록과 함께 CALL_ERROR로 반환하고, 다시 할지는 작업 큐가 retryable로 정한다.
 *
 * <p>응답 구조는 schema로 LLM에 같이 넘겨 Claude처럼 API가 강제할 수 있으면 강제하게 한다. 프롬프트에도 같은 구조를 적어 두는 것은
 * 강제가 없는 LLM을 위해서다(structured outputs는 모든 필드가 required여야 해서 없을 수 있는 필드는 null을 허용한다).
 */
final class LlmTask {

    // 직원-8 제안값. 형식 오류는 같은 텍스트로 재요청해도 고쳐지는 경우가 많지만 세 번째에도 틀리면 프롬프트 문제로 본다.
    static final int FORMAT_RETRIES = 2;

    /** 작업 프롬프트에 같이 넣는 READING_RULES. 입력 구조(input), 라벨 매핑(LabelLinker), 근거 검증(EvidenceVerifier)과 짝이라 함께 고친다. */
    static final String READING_RULES = """
            - 조각은 서류별로 묶여 있고 각 줄 앞의 #숫자가 조각 ID다. 녹음은 "#ID 화자 분:초 글" 모양이다.
            - [피해자], [받은계좌1], [인물1], [지역1] 같은 대괄호는 사람, 번호, 주소를 바꾼 이름표다. 이름표를 그대로 써라. 없는 이름표를 만들지 마라.
            - 누가 사기범인지는 문맥으로 판단해 글로 써라.
            - 근거는 조각 ID와, 그 조각 글에서 그대로 옮긴 짧은 인용문으로 대라. 글자를 고치지 마라.
            """;

    /** 응답 항목의 evidence 필드 구조. 근거 검증이 읽는 필드(fragmentId, quote)와 짝이다. */
    static final String EVIDENCE_SCHEMA = """
            {"type": "array", "items": {
                   "type": "object", "additionalProperties": false, "required": ["fragmentId", "quote"],
                   "properties": {"fragmentId": {"type": "integer"}, "quote": {"type": "string"}}}}""";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 담당자 요청문(마스킹된 것)을 서류 앞에 붙이는 preface. 시스템 프롬프트를 바꾸지 않으려고(PROMPT_VERSION과 자동 작업 fingerprint,
     * 녹화한 응답이 그대로) 입력 쪽에 둔다. 요청문이 근거로 쓰이지 않게 입력에서 못 박는다. 없으면 빈 문자열이라 입력이 요청문 없는 호출과 같다.
     */
    static String instructionPreface(String maskedInstruction) {
        if (maskedInstruction == null) {
            return "";
        }
        return "## 담당자 요청\n담당 직원이 이번 분석에 덧붙인 요청이다. 요청은 무엇을 다시 볼지 알려 줄 뿐 근거가 아니다. "
                + "요청에 적힌 내용도 아래 서류 조각에서 확인한 것만 쓰고, 근거 규칙과 답 형식은 그대로 지켜라.\n"
                + maskedInstruction + "\n\n";
    }

    /** 스키마의 enum 배열. 서류 이름처럼 팀원이 정한 문자열이 따옴표를 가져도 JSON이 깨지지 않게 이스케이프한다. */
    static String jsonArray(List<String> values) {
        return JSON.writeValueAsString(values);
    }

    /**
     * 작업 한 번의 결과. answer는 형식 검사를 통과한 응답이고, 실패하면 null이고 failure가 있다.
     * verifier와 linker는 이번에 실제로 보낸 마스킹된 텍스트와 매핑 테이블로 만든 것이라 응답의 항목을 검증할 때 쓴다.
     */
    record Run(JsonNode answer, LlmFailure failure, List<LlmCall> calls, EvidenceVerifier verifier, LabelLinker linker) {

        /**
         * 응답 항목 하나의 evidence 필드를 보낸 텍스트와 검증한다. 검증은 LLM이 쓴 마스킹된 인용문으로 하고,
         * 담당자 화면에 보일 quote만 가명 라벨을 실제 값으로 바꾼다.
         */
        List<Evidence> evidence(JsonNode item) {
            return item.path("evidence").valueStream()
                    .map(ev -> verifier.verify(ev.path("fragmentId").longValue(), ev.path("quote").stringValue()))
                    .map(e -> new Evidence(e.fragmentId(), linker.display(e.maskedQuote()), e.maskedQuote(), e.verified()))
                    .toList();
        }

        /**
         * 응답 항목 하나의 텍스트 필드(textField)와 근거를 검증해 finding 한 건으로 만든다. 요약, 태깅, 서류 점검, 타임라인이 같이 쓴다.
         * 매핑하지 못한 가명 라벨이나 근거에 없는 금액이 있으면 근거가 모두 맞아도 NEEDS_CHECK다.
         */
        FindingText check(JsonNode item, String textField) {
            String text = item.path(textField).stringValue();
            List<Evidence> evidence = evidence(item);
            List<String> unknown = linker.unknown(text);
            List<String> amounts = verifier.unverifiedAmounts(text, evidence);
            EvidenceStatus status = EvidenceVerifier.status(evidence, !unknown.isEmpty() || !amounts.isEmpty());
            return new FindingText(text, linker.display(text), status, evidence, unknown, amounts);
        }
    }

    private final LlmClient llm;
    private final String system;
    private final String schema;
    private final String promptVersion;
    private final Function<JsonNode, List<String>> shapeErrors;

    /** shapeErrors: 응답 JSON에서 작업이 요구하는 구조와 다른 점들. 없으면 빈 목록 */
    LlmTask(LlmClient llm, String system, String schema, String promptVersion,
            Function<JsonNode, List<String>> shapeErrors) {
        this.llm = llm;
        this.system = system;
        this.schema = schema;
        this.promptVersion = promptVersion;
        this.shapeErrors = shapeErrors;
    }

    Run run(List<EvidenceFragment> fragments, List<MaskLabel> labels) {
        return run("", fragments, labels);
    }

    /** preface는 서류 앞에 붙는 작업 입력이다(태깅의 점검 항목 목록처럼 호출마다 다를 수 있어 프롬프트가 아니라 호출 기록에 남아야 하는 것). */
    Run run(String preface, List<EvidenceFragment> fragments, List<MaskLabel> labels) {
        List<EvidenceFragment> sent = fragments.stream().filter(f -> f.maskedText() != null).toList();
        Map<Long, String> texts = sent.stream().collect(Collectors.toMap(EvidenceFragment::id, EvidenceFragment::maskedText));
        EvidenceVerifier verifier = new EvidenceVerifier(texts);
        LabelLinker linker = new LabelLinker(labels, texts.values());
        String input = preface + input(sent);
        List<LlmCall> calls = new ArrayList<>();
        String user = input;
        List<String> errors = List.of();
        for (int attempt = 0; attempt <= FORMAT_RETRIES; attempt++) {
            LlmReply reply;
            Instant at = Instant.now();
            try {
                reply = llm.complete(system, user, schema);
            } catch (LlmRefusedException e) {
                calls.add(new LlmCall(at, llm.provider(), null, promptVersion, user, null));
                return new Run(null, new LlmFailure(LlmFailure.Kind.REFUSED, "LLM 거절: " + e.getMessage(), false),
                        calls, verifier, linker);
            } catch (RuntimeException e) {
                calls.add(new LlmCall(at, llm.provider(), null, promptVersion, user, null));
                return new Run(null, new LlmFailure(LlmFailure.Kind.CALL_ERROR,
                        e.getClass().getSimpleName() + ": " + e.getMessage(), e instanceof TransientCallException),
                        calls, verifier, linker);
            }
            String output = reply.text();
            calls.add(new LlmCall(at, llm.provider(), reply.model(), promptVersion, user, output));
            JsonNode root = parse(output);
            errors = root == null ? List.of("JSON으로 읽을 수 없음") : shapeErrors.apply(root);
            if (errors.isEmpty()) {
                return new Run(root, null, calls, verifier, linker);
            }
            user = input + "\n\n## 지난 답의 형식 오류\n- " + String.join("\n- ", errors)
                    + "\n지시한 JSON 모양으로만 다시 답하라.";
        }
        return new Run(null, new LlmFailure(LlmFailure.Kind.FORMAT, "형식 오류: " + String.join(", ", errors), false),
                calls, verifier, linker);
    }

    /** 응답 항목 하나의 텍스트 필드(textField)와 evidence 필드 구조를 보고 틀린 점을 errors에 더한다. at은 오류에 적을 위치다. */
    static void itemErrors(JsonNode item, String textField, String at, List<String> errors) {
        JsonNode text = item.path(textField);
        if (!text.isString() || text.stringValue().isBlank()) {
            errors.add(at + "." + textField + "은 빈 칸이 아닌 문자열이어야 함");
        }
        evidenceErrors(item, at, errors);
    }

    /** 응답 항목 하나의 evidence 필드 구조에서 틀린 점을 errors에 더한다. 텍스트 필드가 없는 항목(칸 확인)도 쓴다. */
    static void evidenceErrors(JsonNode item, String at, List<String> errors) {
        if (!item.path("evidence").isArray()) {
            errors.add(at + ".evidence 배열이 없음");
            return;
        }
        List<JsonNode> evidence = item.path("evidence").valueStream().toList();
        for (int j = 0; j < evidence.size(); j++) {
            JsonNode ev = evidence.get(j);
            if (!ev.path("fragmentId").isIntegralNumber()) {
                errors.add(at + ".evidence[" + j + "].fragmentId는 정수여야 함");
            }
            if (!ev.path("quote").isString() || ev.path("quote").stringValue().isBlank()) {
                errors.add(at + ".evidence[" + j + "].quote는 빈 칸이 아닌 문자열이어야 함");
            }
        }
    }

    private static String input(List<EvidenceFragment> sent) {
        Map<String, List<EvidenceFragment>> byDocument = sent.stream()
                .collect(Collectors.groupingBy(EvidenceFragment::document, LinkedHashMap::new, Collectors.toList()));
        StringBuilder sb = new StringBuilder();
        byDocument.forEach((document, list) -> {
            sb.append("## 서류: ").append(document).append('\n');
            for (EvidenceFragment f : list) {
                sb.append('#').append(f.id()).append(' ');
                if (f.speaker() != null) {
                    sb.append(f.speaker()).append(' ');
                }
                if (f.startMs() != null) {
                    int seconds = f.startMs() / 1000;
                    sb.append("%02d:%02d ".formatted(seconds / 60, seconds % 60));
                }
                sb.append(f.maskedText()).append('\n');
            }
        });
        return sb.toString();
    }

    private static JsonNode parse(String output) {
        try {
            return JSON.readTree(output);
        } catch (JacksonException e) {
            return null;
        }
    }
}
