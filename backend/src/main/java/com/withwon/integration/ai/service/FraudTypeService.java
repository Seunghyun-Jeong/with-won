package com.withwon.integration.ai.service;

import com.withwon.domain.incident.FraudType;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.FraudTypeResult;
import com.withwon.integration.ai.dto.MaskLabel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 마스킹된 근거 fragment로 사건의 수법(사기범이 어떻게 접근했는가) 하나를 정하고 이유를 근거와 함께 쓴다(사건 분류).
 * 수법 구분은 금감원의 보이스피싱 유형(기관 사칭형, 대출 빙자형, 메신저 피싱 = 가족·지인 사칭)을 따르고 스미싱을 더했다({@link FraudType}).
 * 수단(악성 앱, 링크 등)은 이 작업이 묻지 않는다. 이미 있는 태깅 결과를 코드가 바꿔 보여 준다({@link com.withwon.domain.incident.FraudMethod}).
 *
 * <p>작업 큐(AiJobService)를 모른다. 입력은 다른 분석과 같은 사건의 fragment 목록과 라벨 표다. 이유는 요약처럼 근거 검증을 거친 finding 한 건이고,
 * 확정은 담당자가 한다. 수법이 확실하지 않으면 OTHER를 고르게 한다. 억지로 맞춘 분류보다 "기타"가 담당자에게 덜 해롭다.
 * 목록 밖 값은 스키마 enum이 막고(Claude), 강제가 없는 LLM이면 형식 오류로 재요청한다(LlmTask).
 */
@Service
public class FraudTypeService {

    public static final String PROMPT_VERSION = "fraud-type-v1";

    static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 아래 근거 조각을 읽고 이 사건의 사기 수법을 아래 목록에서 하나만 골라라.
            """ + LlmTask.READING_RULES + """
            - 수법은 사기범이 피해자에게 처음 어떻게 접근해 속였는가로 고른다. 피해자가 한 행동(앱 설치, 이체 등)이 아니다.
              AGENCY_IMPERSONATION: 기관 사칭. 검찰, 경찰, 금융감독원, 카드사, 은행 같은 기관 직원을 사칭해 계좌가 범죄에 연루됐다거나 자산을 보호해야 한다며 돈을 옮기게 한다.
              FAMILY_IMPERSONATION: 가족·지인 사칭. 자녀, 부모, 지인을 사칭하는 메신저나 문자로 휴대폰이 고장 났다는 식의 사정을 대고 앱 설치, 개인정보, 송금을 요구한다.
              LOAN_SCAM: 대출 빙자. 저금리 대출, 대환대출, 정부지원 대출을 미끼로 수수료, 보증금, 기존 대출 상환, 거래실적 명목의 돈이나 정보를 요구한다.
              SMISHING: 스미싱. 택배, 청첩장, 부고장, 과태료 고지서 같은 것을 가장한 문자의 링크를 누르게 해 악성 앱을 설치시키며 시작한다. 링크 문자가 시작이어도 그 뒤 전화로 기관 직원을 사칭해 이체시켰다면 AGENCY_IMPERSONATION이다.
              OTHER: 기타. 위 어디에도 맞지 않거나 서류만으로 확실하지 않다.
            - 확실하지 않으면 억지로 맞추지 말고 OTHER를 골라라.
            - reason에는 그 수법이라고 본 이유를 한두 문장으로 쓰고, evidence에는 그 이유를 뒷받침하는 조각을 대라.
            - 과실이나 배상 여부 같은 판단은 쓰지 마라. 판단은 담당자가 한다.
            JSON 하나로만 답하라:
            {"fraudType": "수법", "reason": "그 수법이라고 본 이유", "evidence": [{"fragmentId": 123, "quote": "조각 글에서 옮긴 부분"}]}""";

    private static final List<String> CANDIDATES = Arrays.stream(FraudType.values()).map(Enum::name).toList();

    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["fraudType", "reason", "evidence"],
             "properties": {"fraudType": {"type": "string", "enum": %s}, "reason": {"type": "string"}, "evidence": %s}}"""
            .formatted(LlmTask.jsonArray(CANDIDATES), LlmTask.EVIDENCE_SCHEMA);

    private final LlmTask task;

    public FraudTypeService(LlmClient llm) {
        this.task = new LlmTask(llm, SYSTEM, SCHEMA, PROMPT_VERSION, FraudTypeService::shapeErrors);
    }

    /** 마스킹에 실패한 fragment(maskedText null)는 LlmTask가 보내지 않는다. */
    public FraudTypeResult classify(List<EvidenceFragment> fragments, List<MaskLabel> labels) {
        LlmTask.Run run = task.run(fragments, labels);
        if (run.answer() == null) {
            return new FraudTypeResult(null, null, run.failure(), run.calls());
        }
        return new FraudTypeResult(FraudType.valueOf(run.answer().path("fraudType").stringValue()),
                run.check(run.answer(), "reason"), null, run.calls());
    }

    private static List<String> shapeErrors(JsonNode root) {
        List<String> errors = new ArrayList<>();
        JsonNode type = root.path("fraudType");
        if (!type.isString() || !CANDIDATES.contains(type.stringValue())) {
            errors.add("fraudType " + type + "는 수법 목록(" + String.join(", ", CANDIDATES) + ")에 없음");
        }
        LlmTask.itemErrors(root, "reason", "응답", errors);
        return errors;
    }
}
