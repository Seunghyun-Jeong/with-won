package com.withwon.integration.ai.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.PrecheckFieldsResult;
import com.withwon.integration.ai.dto.ReadLine;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 정규식(FormFieldExtractor)이 못 찾은 필수 칸이 서류에 채워져 있는지 LLM에 묻는다(피해-27). 합의한 순서는 "양식 서류는 OCR 줄과 정규식 먼저,
 * 안 되면 LLM과 인용문 검증"이고, 이 클래스가 그 둘째 단계다. 정규식이 다 찾으면 부르지 않는다(부를지는 UploadPrecheckService가 정한다).
 *
 * <p>LLM에게 값을 옮겨 적게 하지 않고 칸이 채워졌는지(filled)만 묻는다. 입력은 마스킹된 글이라 사건번호, 계좌, 이름이 [가린 번호]나 가린 글자로
 * 바뀌어 있어, 값을 받아도 앱 입력과 비교할 수 없고 가린 글자를 값으로 오인할 수 있어서다. 그래서 채워졌다고 판정된 칸은 앱 입력 비교를 하지 않는다.
 * 채워짐은 근거(fragmentId, quote)가 보낸 글에 그대로 있을 때(VERIFIED)만 믿는다. 호출 실패(거절, 형식 오류 재시도 소진, 호출 오류)는
 * 막을 이유가 아니라 장애라 호출한 쪽이 점검 불가로 넘긴다.
 *
 * <p>근거 줄은 코드가 라벨로 한 번 더 확인한다. 마스킹이 발급번호, 사건번호, 계좌처럼 번호 칸을 모두 "[가린 번호]" 같은 라벨로 바꿔 LLM이 다른 번호 줄
 * ("제[가린 번호]호")을 사건번호의 근거로 댈 수 있고, 그 인용문은 원문에 있어 근거 검증(EvidenceVerifier)도 통과하기 때문이다(진짜 Claude로 확인).
 * 그래서 filled이고 VERIFIED여도 근거 줄이나 그 줄과 같은 행(같은 쪽, bbox 기준, FormFieldExtractor.sameRow)의 줄에 칸의 라벨({@link #LABELS})과
 * 값 모양(사건번호, 계좌, 금액, 이름은 FormFieldExtractor와 같은 규칙)이 둘 다 있을 때만 채워진 것으로 본다. 라벨만 있고 값이 빈 칸을 LLM이 채워졌다고
 * 답한 적이 있어서다("접수번호 경찰서 (날짜)"에 번호가 없는데 통과). 값 모양은 위치(라벨 오른쪽)는 보지 않는다. 정규식이 위치 때문에 못 찾은 값을
 * 보완하는 것이 이 클래스의 역할이다. 발급기관은 "경찰서장" 자체가 값이라 라벨 확인만 한다. 판단은 코드가 하고 LLM은 어느 줄을 볼지 고르는 데만 쓴다. 근거의 fragment ID는 서류 줄 번호(seq)와 같게 보낸다
 * (AiJobService.precheck). 라벨은 원본 OCR 줄에서 공백을 무시하고 찾는다.
 *
 * <p>칸 이름은 스키마 enum({@link #FIELDS})으로 막고, 강제가 없는 LLM이면 형식 오류로 재요청한다(LlmTask).
 */
@Service
public class PrecheckFieldsService {

    public static final String PROMPT_VERSION = "precheck-fields-v2";

    public static final String NAME = "이름";
    public static final String VICTIM_ACCOUNT = "피해자 계좌";
    public static final String AMOUNT = "거래 금액";
    public static final String CASE_NUMBER = "사건번호";
    public static final String ISSUER = "발급기관";

    /** 물을 수 있는 칸. 스키마, fingerprint, 형식 검사가 모두 이 목록 하나를 쓴다. */
    static final List<String> FIELDS = List.of(NAME, VICTIM_ACCOUNT, AMOUNT, CASE_NUMBER, ISSUER);

    /**
     * 칸마다 서류에 찍힌 라벨 단어(공백 무시). 하나라도 있으면 된다. 거래 금액은 신청서의 "금액 또는 가상자산의 종류 및 수량" 라벨이 줄마다 쪼개져
     * 값과 같은 행에는 "종류 및"만 남을 때가 있어 둘 다 둔다(김우리 신청서 전자본, 스캔본, 촬영본으로 확인).
     */
    static final Map<String, List<String>> LABELS = Map.of(
            NAME, List.of("성명"),
            VICTIM_ACCOUNT, List.of("피해자계좌"),
            AMOUNT, List.of("금액", "종류및"),
            CASE_NUMBER, List.of("접수번호", "사건번호"),
            ISSUER, List.of("경찰서장"));

    static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 아래 근거 조각은 서류 하나에서 읽은 글이고, 입력 앞에 서류 종류와 확인할 칸 목록이 있다.
            목록의 칸마다 서류에 값이 적혀 있는지 판단하라.
            """ + LlmTask.READING_RULES + """
            - 칸:
              이름: 신청인이나 피해자의 성명 칸.
              피해자 계좌: 피해자 명의 계좌번호 칸.
              거래 금액: 이체한 금액 칸.
              사건번호: 사건 접수번호(경찰서 이름과 연도-번호).
              발급기관: 확인원을 발급한 경찰서(경찰서장).
            - 개인정보는 이름표나 가린 글자로 바뀌어 있다. 값을 옮겨 적지 말고, 칸에 값이나 그 값을 바꾼 이름표가 적혀 있으면 filled를 true로 하라.
              칸 라벨만 있고 값이 비어 있거나 칸을 찾을 수 없으면 false로 하라.
            - filled가 true이면 evidence에 그 칸의 라벨(칸 이름이 적힌 글, 예: 접수번호, 성명)이 있는 조각을 대라. 라벨이 없는 다른 번호 줄을 대지 마라. false이면 evidence는 빈 배열로 하라.
            - 목록에 있는 칸마다 하나씩, 목록에 없는 칸은 쓰지 마라.
            JSON 하나로만 답하라:
            {"fields": [{"name": "칸 이름", "filled": true, "evidence": [{"fragmentId": 123, "quote": "조각 글에서 옮긴 부분"}]}]}""";

    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["fields"],
             "properties": {"fields": {"type": "array", "items": {
               "type": "object", "additionalProperties": false, "required": ["name", "filled", "evidence"],
               "properties": {"name": {"type": "string", "enum": %s}, "filled": {"type": "boolean"}, "evidence": %s}}}}}"""
            .formatted(LlmTask.jsonArray(FIELDS), LlmTask.EVIDENCE_SCHEMA);

    private final LlmClient llm;

    public PrecheckFieldsService(LlmClient llm) {
        this.llm = llm;
    }

    /** 작업 fingerprint에 넣는 값. 프롬프트 버전과 칸 목록이 바뀌면 달라진다. */
    static String inputVersion() {
        return PROMPT_VERSION + "\n" + String.join(",", FIELDS);
    }

    /** asked는 FIELDS에 있는 칸 이름이다. fragments의 ID는 lines의 줄 번호(1부터)와 같아야 한다. 마스킹에 실패한 fragment(maskedText null)는 LlmTask가 보내지 않는다. */
    public PrecheckFieldsResult check(DocumentType type, List<String> asked, List<EvidenceFragment> fragments, List<MaskLabel> labels,
            List<ReadLine> lines) {
        String preface = "## 서류 종류\n" + type.label() + "\n\n## 확인할 칸\n"
                + String.join("\n", asked.stream().map(f -> "- " + f).toList()) + "\n\n";
        LlmTask.Run run = new LlmTask(llm, SYSTEM, SCHEMA, PROMPT_VERSION, PrecheckFieldsService::shapeErrors)
                .run(preface, fragments, labels);
        if (run.answer() == null) {
            return new PrecheckFieldsResult(null, run.failure(), run.calls());
        }
        Set<String> filled = new HashSet<>();
        for (JsonNode item : run.answer().path("fields").valueStream().toList()) {
            String name = item.path("name").stringValue();
            if (asked.contains(name) && item.path("filled").booleanValue()
                    && labeled(name, run.evidence(item), lines)) {
                filled.add(name);
            }
        }
        return new PrecheckFieldsResult(filled, null, run.calls());
    }

    /** 근거가 검증됐고(VERIFIED), 근거 줄이나 같은 행의 줄에 칸의 라벨이 있는가 */
    private static boolean labeled(String field, List<Evidence> evidence, List<ReadLine> lines) {
        if (EvidenceVerifier.status(evidence, false) != EvidenceStatus.VERIFIED) {
            return false;
        }
        for (Evidence e : evidence) {
            long seq = e.fragmentId();
            if (seq < 1 || seq > lines.size()) {
                continue;
            }
            ReadLine cited = lines.get((int) seq - 1);
            List<ReadLine> row = lines.stream()
                    .filter(l -> l.page() == cited.page() && (l == cited || FormFieldExtractor.sameRow(l, cited))).toList();
            if (row.stream().anyMatch(l -> hasLabel(field, l)) && row.stream().anyMatch(l -> hasValue(field, l))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLabel(String field, ReadLine line) {
        String text = line.text().replaceAll("\\s+", "");
        return LABELS.get(field).stream().anyMatch(text::contains);
    }

    private static boolean hasValue(String field, ReadLine line) {
        String text = line.text();
        return switch (field) {
            case NAME -> FormFieldExtractor.NAME.matcher(text.strip()).find() && !FormFieldExtractor.isLabel(text);
            case VICTIM_ACCOUNT -> FormFieldExtractor.ACCOUNT.matcher(text).find();
            case AMOUNT -> !AmountNormalizer.find(text).isEmpty();
            // OCR이 하이픈 앞뒤에 공백을 넣기도 해서 공백을 지우고 본다.
            case CASE_NUMBER -> FormFieldExtractor.CASE_NUMBER_VALUE.matcher(text.replaceAll("\\s+", "")).find();
            default -> true;
        };
    }

    private static List<String> shapeErrors(JsonNode root) {
        List<String> errors = new ArrayList<>();
        if (!root.path("fields").isArray()) {
            errors.add("fields 배열이 없음");
            return errors;
        }
        int i = 0;
        for (JsonNode item : root.path("fields").valueStream().toList()) {
            String at = "fields[" + i++ + "]";
            JsonNode name = item.path("name");
            if (!name.isString() || !FIELDS.contains(name.stringValue())) {
                errors.add(at + ".name " + name + "는 칸 목록(" + String.join(", ", FIELDS) + ")에 없음");
            }
            if (!item.path("filled").isBoolean()) {
                errors.add(at + ".filled는 true나 false여야 함");
            }
            LlmTask.evidenceErrors(item, at, errors);
        }
        return errors;
    }
}
