package com.withwon.integration.ai.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.MaskLabel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 종류가 정해지지 않은 기타 증빙(EVIDENCE) 서류 하나를 마스킹된 글로 분류하고 이유를 근거와 함께 쓴다(직원-5 AI 자동 분류).
 * 결과는 제안일 뿐이라 evidence_files.document_type은 바꾸지 않는다. 고객과 담당자 값은 사람의 결정이고 AI만 기계 값이라,
 * 나중에 필수 서류 체크리스트가 document_type을 읽을 때 AI 오분류가 '갖춤'으로 통과하지 않게 한다(정리는 AI, 결정은 사람).
 * 담당자는 EMP-09 CLASSIFICATION(ClassificationReviewService)으로 확정하고, 그때 classification_source가 EMPLOYEE가 된다.
 *
 * <p>작업 큐(AiJobService)를 모른다. 입력은 서류 하나의 fragment 목록과 라벨 표뿐이라, 나중에 고객 화면이 업로드 직후에 불러도 같은 코드가 돈다.
 * 어느 서류를 언제 분류할지(EVIDENCE만, 읽기가 끝난 뒤)는 큐 쪽 규칙이고 {@link #isTarget}만 여기서 같이 쓴다.
 *
 * <p>서류 이름은 {@link #DOCUMENT}로 고정한다. 서류 종류나 파일 이름을 이름으로 주면 LLM이 그 이름을 따라 답한다(파일 이름에는 실명도 있다).
 * 고를 수 있는 종류(CANDIDATES)는 DocumentType에서 PRIVACY_CONSENT만 뺀 것이다. 동의서는 고객이 앱에서 만들어 올려 분류할 일이 없어서다.
 * EVIDENCE는 "어느 종류에도 맞지 않음"이다. 후보 밖 값은 스키마 enum이 막고(Claude), 강제가 없는 LLM이면 형식 오류로 재요청한다(LlmTask).
 * 12-02에 서류 종류 목록을 팀원 값으로 통일하면서 프롬프트 버전을 v2로 올렸다. fingerprint가 바뀌어 옛 분류 결과는 다시 돈다.
 */
@Service
public class ClassifyService {

    public static final String PROMPT_VERSION = "classify-v2";
    /** LLM 입력의 서류 이름. 종류를 드러내지 않는다. */
    public static final String DOCUMENT = "분류할 서류";

    static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 아래 근거 조각은 서류 하나에서 읽은 글이다. 이 서류가 어떤 종류인지 아래 목록에서 하나만 골라라.
            """ + LlmTask.READING_RULES + """
            - 서류 종류:
              RELIEF_APPLICATION: 피해구제신청서. 피해자가 쓴 신청서로 신청인, 피해 경위, 피해 금액, 입금 계좌 칸이 있다.
              INCIDENT_CONFIRMATION: 사건사고사실확인원. 경찰서가 발급한 확인서로 사건 번호, 피해 일시, 피해 내용이 있다.
              ID_CARD: 신분증. 주민등록증, 운전면허증처럼 신분을 확인하는 서류다.
              TRANSFER_HISTORY: 이체 내역 캡처. 이체 내역을 화면으로 찍은 것으로 이체 일시, 받는 계좌, 금액이 있다.
              PHOTO: 사진. 문자, 앱 화면, 카톡 대화 등 이체 내역이 아닌 화면을 찍은 것이다.
              CALL_RECORDING: 통화 녹음. 통화 녹음 파일에서 받아 쓴 글이다.
              TRANSCRIPT: 녹취록. 통화나 대화를 화자와 시각이 붙은 발화로 사람이 정리한 문서다.
              EVIDENCE: 기타 증빙. 위 어느 종류에도 맞지 않는 서류다. 카톡 내보내기 글도 여기에 든다.
            - 서류 이름은 알려 주지 않는다. 글의 서식 제목, 항목, 말투만 보고 골라라. 확실하지 않으면 억지로 맞추지 말고 EVIDENCE를 골라라.
            - reason에는 그 종류라고 본 이유를 한두 문장으로 쓰고, evidence에는 그 이유를 뒷받침하는 조각을 대라.
            JSON 하나로만 답하라:
            {"documentType": "서류 종류", "reason": "그 종류라고 본 이유", "evidence": [{"fragmentId": 123, "quote": "조각 글에서 옮긴 부분"}]}""";

    /** LLM이 고를 수 있는 종류. 스키마, fingerprint, 형식 검사가 모두 이 목록 하나를 쓴다. */
    private static final List<String> CANDIDATES = Arrays.stream(DocumentType.values())
            .filter(t -> t != DocumentType.PRIVACY_CONSENT).map(Enum::name).toList();

    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["documentType", "reason", "evidence"],
             "properties": {"documentType": {"type": "string", "enum": %s}, "reason": {"type": "string"}, "evidence": %s}}"""
            .formatted(LlmTask.jsonArray(CANDIDATES), LlmTask.EVIDENCE_SCHEMA);

    private final LlmClient llm;

    public ClassifyService(LlmClient llm) {
        this.llm = llm;
    }

    /** 마스킹에 실패한 fragment(maskedText null)는 LlmTask가 보내지 않는다. */
    public ClassifyResult classify(List<EvidenceFragment> fragments, List<MaskLabel> labels) {
        LlmTask.Run run = new LlmTask(llm, SYSTEM, SCHEMA, PROMPT_VERSION, ClassifyService::shapeErrors)
                .run(fragments, labels);
        if (run.answer() == null) {
            return new ClassifyResult(null, null, run.failure(), run.calls());
        }
        return new ClassifyResult(DocumentType.valueOf(run.answer().path("documentType").stringValue()),
                run.check(run.answer(), "reason"), null, run.calls());
    }

    /** 분류할 서류인지: 종류가 EVIDENCE이고 담당자가 고친 적이 없다. 작업을 만들 때와 돌기 직전에 같이 본다. */
    public static boolean isTarget(String documentType, String classificationSource) {
        return DocumentType.EVIDENCE.name().equals(documentType)
                && !EvidenceFile.CLASSIFICATION_SOURCE_EMPLOYEE.equals(classificationSource);
    }

    /** 작업 fingerprint에 넣는 값. 프롬프트 버전과 종류 목록이 바뀌면 달라진다(JobKeys.classifyFingerprint). */
    static String inputVersion() {
        return PROMPT_VERSION + "\n" + String.join(",", CANDIDATES);
    }

    private static List<String> shapeErrors(JsonNode root) {
        List<String> errors = new ArrayList<>();
        JsonNode type = root.path("documentType");
        if (!type.isString() || !CANDIDATES.contains(type.stringValue())) {
            errors.add("documentType " + type + "는 서류 종류 목록(" + String.join(", ", CANDIDATES) + ")에 없음");
        }
        LlmTask.itemErrors(root, "reason", "응답", errors);
        return errors;
    }
}
