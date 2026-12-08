package com.withwon.integration.ai.service;

import com.withwon.domain.ai.AnalysisScope;
import com.withwon.domain.ai.JobType;
import com.withwon.domain.incident.FraudType;
import com.withwon.domain.timeline.TimePrecision;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.ClassifySuggestion;
import com.withwon.integration.ai.dto.DocCheckResult;
import com.withwon.integration.ai.dto.DocumentCheck;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceRef;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.FraudTypeResult;
import com.withwon.integration.ai.dto.SimilarInput;
import com.withwon.integration.ai.dto.SimilarInputs;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.dto.SummaryCheck;
import com.withwon.integration.ai.dto.StoredFraudType;
import com.withwon.integration.ai.dto.StoredSimilarPick;
import com.withwon.integration.ai.dto.SummaryResult;
import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.dto.TagResult;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 다섯 분석 작업(타임라인, 요약, 서류 점검, 태깅, 사건 분류)과 서류 분류(CLASSIFY)의 결과를 timeline_events 행과 analysis_data JSON으로 옮기고 request_data를 다시 읽는 순수 함수.
 * DB 없이 테스트한다.
 *
 * <p>fragment 번호: 저장 키는 (서류 버전 번호, seq)이다. LLM에는 그 호출에서만 쓰는 번호 1..N을 매겨 보내고(마스킹에 실패한 줄은 뺌)
 * 번호 i가 어느 줄인지는 분석 작업 request_data의 fragments[i-1]에 둔다. LLM 쪽 코드(LlmTask, EvidenceVerifier, 응답 스키마의
 * fragmentId 정수)와 녹화한 응답을 안 바꿔도 되고, 짧은 번호라 LLM이 옮기기 쉽다. 결과를 저장할 때 근거를 (서류 버전, seq)로 바꿔 두면
 * 담당자 화면이 저장된 근거로 원본 줄(bbox)을 바로 찾는다.
 */
final class AnalysisRows {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 근거로 댈 수 있는 줄 하나의 저장 키 */
    record FragmentRef(long evidenceVersionId, int seq) {
    }

    private AnalysisRows() {
    }

    static TimePrecision precision(LocalDate date, LocalTime time) {
        if (date == null) {
            return TimePrecision.UNKNOWN;
        }
        return time == null ? TimePrecision.DAY : TimePrecision.MINUTE;
    }

    /** 날짜만 알면 그날 0시, 날짜를 모르면 null이다(시각만 아는 것은 evidenceData의 time에 남긴다). */
    static LocalDateTime occurredAt(LocalDate date, LocalTime time) {
        if (date == null) {
            return null;
        }
        return time == null ? date.atStartOfDay() : date.atTime(time);
    }

    /**
     * timeline_events.evidence_data. what은 LLM이 쓴 그대로(가명 라벨 포함)이고 description은 실제 값으로 바꾼 텍스트다.
     * time은 날짜 없이 시각만 있을 때만 남긴다(날짜가 있으면 occurred_at에 들어 있다).
     */
    static String evidenceData(com.withwon.integration.ai.dto.TimelineEvent event, List<FragmentRef> table) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("what", event.what());
        data.put("status", event.status().name());
        data.put("time", event.date() == null && event.time() != null ? event.time().toString() : null);
        data.put("evidence", evidence(event.evidence(), table));
        data.put("unknownLabels", event.unknownLabels());
        data.put("unverifiedAmounts", event.unverifiedAmounts());
        return JSON.writeValueAsString(data);
    }

    /** 근거를 (서류 버전, seq)로 바꾼다. 범위 밖이거나 null인 fragment 번호는 서류 버전과 seq가 null이다. */
    private static List<EvidenceRef> evidence(List<Evidence> evidence, List<FragmentRef> table) {
        List<EvidenceRef> refs = new ArrayList<>();
        for (Evidence e : evidence) {
            FragmentRef ref = e.fragmentId() == null || e.fragmentId() < 1 || e.fragmentId() > table.size()
                    ? null : table.get(e.fragmentId().intValue() - 1);
            refs.add(new EvidenceRef(ref == null ? null : ref.evidenceVersionId(), ref == null ? null : ref.seq(),
                    e.quote(), e.maskedQuote(), e.verified()));
        }
        return refs;
    }

    /** finding 한 건. FindingText 필드 그대로이고 근거만 (서류 버전, seq)로 바꾼다. */
    private static Map<String, Object> finding(FindingText f, List<FragmentRef> table) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("text", f.text());
        data.put("displayText", f.displayText());
        data.put("status", f.status().name());
        data.put("evidence", evidence(f.evidence(), table));
        data.put("unknownLabels", f.unknownLabels());
        data.put("unverifiedAmounts", f.unverifiedAmounts());
        return data;
    }

    private static Map<String, Object> head(JobType type, String promptVersion, String model, List<Long> evidenceVersionIds) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", type.name());
        data.put("promptVersion", promptVersion);
        data.put("model", model);
        data.put("evidenceVersionIds", evidenceVersionIds);
        return data;
    }

    /** 타임라인 항목은 timeline_events에만 두어 두 벌이 되지 않게 하므로 공통 필드(type, promptVersion, model, evidenceVersionIds)만 남긴다. */
    static String timelineData(String promptVersion, String model, List<Long> evidenceVersionIds) {
        return JSON.writeValueAsString(head(JobType.TIMELINE, promptVersion, model, evidenceVersionIds));
    }

    static String summaryData(String promptVersion, String model, List<Long> evidenceVersionIds, SummaryResult result,
            List<FragmentRef> table) {
        Map<String, Object> data = head(JobType.SUMMARY, promptVersion, model, evidenceVersionIds);
        data.put("sentences", result.sentences().stream().map(f -> finding(f, table)).toList());
        data.put("checks", result.checks().stream().map(f -> finding(f, table)).toList());
        return JSON.writeValueAsString(data);
    }

    /** versionIdByDocument: LLM에 보낸 서류 이름 -> 서류 버전 번호. 이름이 없으면 입력과 결과가 어긋난 것이라 예외를 던진다. */
    static String docCheckData(String promptVersion, String model, List<Long> evidenceVersionIds, DocCheckResult result,
            List<FragmentRef> table, Map<String, Long> versionIdByDocument) {
        List<Map<String, Object>> documents = new ArrayList<>();
        for (var check : result.documents()) {
            Long versionId = versionIdByDocument.get(check.document());
            if (versionId == null) {
                throw new IllegalStateException("입력에 없는 서류 이름: " + check.document());
            }
            Map<String, Object> document = new LinkedHashMap<>();
            document.put("evidenceVersionId", versionId);
            document.put("document", check.document());
            document.put("needsSupplement", check.needsSupplement());
            document.put("issues", check.issues().stream().map(f -> finding(f, table)).toList());
            documents.add(document);
        }
        Map<String, Object> data = head(JobType.DOC_CHECK, promptVersion, model, evidenceVersionIds);
        data.put("documents", documents);
        return JSON.writeValueAsString(data);
    }

    /**
     * 태그는 finding 필드를 펼쳐 itemCode, status가 각 태그 맨 위에 오게 한다. 사건끼리 비교할 때 $.tags[*].itemCode로 찾고
     * 나중에 multi-valued index를 걸 수 있다. items(이번에 넘긴 항목 코드)는 목록이 바뀐 뒤에도 "안 본 항목"과 "못 찾은 항목"을 가르려고 남긴다.
     */
    static String taggingData(String promptVersion, String model, List<Long> evidenceVersionIds, List<CheckItem> items,
            TagResult result, List<FragmentRef> table) {
        List<Map<String, Object>> tags = result.tags().stream().map(t -> {
            Map<String, Object> tag = new LinkedHashMap<>();
            tag.put("itemCode", t.itemCode());
            tag.put("kind", t.kind().name());
            tag.putAll(finding(t.finding(), table));
            return tag;
        }).toList();
        Map<String, Object> data = head(JobType.TAGGING, promptVersion, model, evidenceVersionIds);
        data.put("items", items.stream().map(CheckItem::code).toList());
        data.put("tags", tags);
        data.put("notFound", result.notFound());
        return JSON.writeValueAsString(data);
    }

    /**
     * 서류 분류 결과. 서류 버전 하나가 입력이라 evidenceVersionIds에는 그 하나만 든다. 종류는 제안이라 evidence_files에는 쓰지 않고 여기에만 둔다.
     * reason은 근거 검증을 거친 finding이고 근거는 (서류 버전, seq)로 저장한다.
     */
    static String classifyData(String promptVersion, String model, long evidenceVersionId, ClassifyResult result,
            List<FragmentRef> table) {
        Map<String, Object> data = head(JobType.CLASSIFY, promptVersion, model, List.of(evidenceVersionId));
        data.put("documentType", result.documentType().name());
        data.put("reason", finding(result.reason(), table));
        return JSON.writeValueAsString(data);
    }

    /** 사건 분류 결과. reason은 근거 검증을 거친 finding이고 근거는 (서류 버전, seq)로 저장한다. */
    static String fraudTypeData(String promptVersion, String model, List<Long> evidenceVersionIds, FraudTypeResult result,
            List<FragmentRef> table) {
        Map<String, Object> data = head(JobType.FRAUD_TYPE, promptVersion, model, evidenceVersionIds);
        data.put("fraudType", result.fraudType().name());
        data.put("reason", finding(result.reason(), table));
        return JSON.writeValueAsString(data);
    }

    /** 사건 분류 결과(FRAUD_TYPE analysis_data)를 되읽는다. */
    static StoredFraudType fraudType(String analysisData) {
        JsonNode data = JSON.readTree(analysisData);
        JsonNode reason = data.path("reason");
        return new StoredFraudType(FraudType.valueOf(data.path("fraudType").stringValue()),
                reason.path("displayText").stringValue(), JSON.writeValueAsString(reason));
    }

    /** 분류 결과(CLASSIFY analysis_data)의 제안. reason은 담당자용 표시 텍스트다. */
    static ClassifySuggestion classification(String analysisData) {
        JsonNode data = JSON.readTree(analysisData);
        JsonNode reason = data.path("reason");
        return new ClassifySuggestion(data.path("documentType").stringValue(), reason.path("displayText").stringValue(),
                reason.path("status").stringValue(), JSON.writeValueAsString(reason.path("evidence")));
    }

    /**
     * 태깅 결과(TAGGING analysis_data)의 tags[]를 판정(CompJudgeService) 입력 TagItem으로 되읽는다. 태그-거래 연결(txsOf)이
     * finding.text()와 evidence().maskedQuote()를 쓰므로 그 둘과 status만 그대로 살리고, fragmentId는 쓰지 않아 null로 둔다
     * (저장된 근거는 이미 evidenceVersionId+seq로 바뀌어 있어 원래 fragmentId를 복원할 수 없다).
     */
    static List<TagItem> tags(String analysisData) {
        return JSON.readTree(analysisData).path("tags").valueStream()
                .map(t -> new TagItem(t.path("itemCode").stringValue(),
                        CheckItem.Kind.valueOf(t.path("kind").stringValue()),
                        new FindingText(t.path("text").stringValue(), t.path("displayText").stringValue(),
                                EvidenceStatus.valueOf(t.path("status").stringValue()),
                                t.path("evidence").valueStream()
                                        .map(AnalysisRows::storedEvidence)
                                        .toList(),
                                t.path("unknownLabels").valueStream().map(JsonNode::stringValue).toList(),
                                t.path("unverifiedAmounts").valueStream().map(JsonNode::stringValue).toList())))
                .toList();
    }

    /**
     * 저장된 근거 하나를 되읽는다. maskedQuote 키가 없는 건 이 필드를 넣기 전에 저장된 옛 행이고, 그때는 quote가 마스킹된 값이었으므로
     * 그 quote를 maskedQuote로 읽는다(값이 없을 때 임의로 채우는 것이 아니라 옛 저장 모양을 읽는 것이다).
     */
    private static Evidence storedEvidence(JsonNode e) {
        String quote = e.path("quote").stringValue();
        String maskedQuote = e.has("maskedQuote") ? e.path("maskedQuote").stringValue() : quote;
        return new Evidence(null, quote, maskedQuote, e.path("verified").booleanValue());
    }

    /** 태깅 결과(TAGGING analysis_data)의 서로 다른 항목 코드. 근거를 하나도 확인하지 못한(NO_EVIDENCE) 태그는 TaggingService가 못 찾은 것으로 치므로 뺀다. */
    static Set<String> tagCodes(String analysisData) {
        Set<String> codes = new LinkedHashSet<>();
        for (JsonNode t : JSON.readTree(analysisData).path("tags")) {
            if (!EvidenceStatus.NO_EVIDENCE.name().equals(t.path("status").stringValue())) {
                codes.add(t.path("itemCode").stringValue());
            }
        }
        return codes;
    }

    /** 요약 결과(SUMMARY analysis_data)의 문장 글. LLM이 쓴 그대로이고 가명 라벨이 들어 있다(실제 값으로 바꾼 displayText가 아니다). */
    static List<String> summaryTexts(String analysisData) {
        return JSON.readTree(analysisData).path("sentences").valueStream().map(s -> s.path("text").stringValue()).toList();
    }

    /** AI 고르기 작업(SIMILAR) request_data: {"current":{...},"currentItemCodes":[...],"candidates":[{...},...]} */
    static String similarRequestData(SimilarInputs inputs) {
        return JSON.writeValueAsString(inputs);
    }

    static SimilarInputs similarInputs(String requestData) {
        JsonNode root = JSON.readTree(requestData);
        return new SimilarInputs(similarInput(root.path("current")),
                root.path("currentItemCodes").valueStream().map(JsonNode::stringValue).toList(),
                root.path("candidates").valueStream().map(AnalysisRows::similarInput).toList());
    }

    private static SimilarInput similarInput(JsonNode n) {
        return new SimilarInput(n.path("incidentId").longValue(), n.path("taggingVersionId").longValue(),
                n.path("summaryVersionId").longValue(), n.path("fraudTypeVersionId").isNumber() ? n.path("fraudTypeVersionId").longValue() : null,
                n.path("decisionId").isNumber() ? n.path("decisionId").longValue() : null,
                n.path("score").isNumber() ? n.path("score").intValue() : null);
    }

    /**
     * AI 고르기 결과. candidates는 입력의 후보를 번호(caseNo, 1부터), 사건 id, 점수로 남기고, picks는 고른 사례마다
     * 사례 번호, 사건 id, contrast, reason, differences를 finding 필드 그대로 저장한다. 결정 값과 배상 비율은 저장하지 않는다
     * (화면 응답 때 DB 결정에서 읽는다). 근거는 서류 줄이 아니라 요약 문장을 가리키므로 (서류 버전, seq) 대신
     * (사건 구분 caseNo, 그 사건 요약의 문장 번호 sentenceNo)로 저장한다. caseNo 0은 현재 사건이다.
     * 입력(inputs)은 어느 사건과 어느 결과로 만든 것인지 남긴다.
     */
    static String similarData(String promptVersion, String model, SimilarInputs inputs, SimilarResult result) {
        Map<String, Object> data = head(JobType.SIMILAR, promptVersion, model, List.of());
        data.put("inputs", inputs);
        data.put("candidates", IntStream.range(0, inputs.candidates().size()).mapToObj(i -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("caseNo", i + 1);
            item.put("incidentId", inputs.candidates().get(i).incidentId());
            item.put("score", inputs.candidates().get(i).score());
            return item;
        }).toList());
        data.put("picks", result.picks().stream().map(p -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("caseNo", p.caseNo());
            item.put("incidentId", inputs.candidates().get(p.caseNo() - 1).incidentId());
            item.put("contrast", p.contrast());
            item.put("reason", similarFinding(p.reason(), result.sentences()));
            item.put("differences", p.differences().stream().map(f -> similarFinding(f, result.sentences())).toList());
            return item;
        }).toList());
        return JSON.writeValueAsString(data);
    }

    /** 저장된 AI 고르기 결과의 고른 사례들. 결정 id는 저장한 입력(inputs.candidates)의 같은 번호 후보에서 가져온다. */
    static List<StoredSimilarPick> similarPicks(String analysisData) {
        JsonNode data = JSON.readTree(analysisData);
        List<JsonNode> candidates = data.path("inputs").path("candidates").valueStream().toList();
        return data.path("picks").valueStream().map(p -> new StoredSimilarPick(p.path("caseNo").intValue(),
                p.path("incidentId").longValue(), candidates.get(p.path("caseNo").intValue() - 1).path("decisionId").longValue(),
                p.path("contrast").booleanValue(), JSON.writeValueAsString(p.path("reason")),
                JSON.writeValueAsString(p.path("differences")))).toList();
    }

    private static Map<String, Object> similarFinding(FindingText f, List<SimilarResult.SentenceRef> sentences) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("text", f.text());
        data.put("displayText", f.displayText());
        data.put("status", f.status().name());
        data.put("evidence", f.evidence().stream().map(e -> {
            SimilarResult.SentenceRef ref = e.fragmentId() == null || e.fragmentId() < 1 || e.fragmentId() > sentences.size()
                    ? null : sentences.get(e.fragmentId().intValue() - 1);
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("evidenceVersionId", null);
            ev.put("seq", null);
            ev.put("caseNo", ref == null ? null : ref.caseNo());
            ev.put("sentenceNo", ref == null ? null : ref.sentenceNo());
            ev.put("quote", e.quote());
            ev.put("maskedQuote", e.maskedQuote());
            ev.put("verified", e.verified());
            return ev;
        }).toList());
        data.put("unknownLabels", f.unknownLabels());
        data.put("unverifiedAmounts", f.unverifiedAmounts());
        return data;
    }

    /** 서류 점검 결과(DOC_CHECK analysis_data)의 documents[]. 서류 점검 결과 JSON 모양은 {@link #docCheckData}가 쓴다. */
    static List<DocumentCheck> docChecks(String analysisData) {
        return JSON.readTree(analysisData).path("documents").valueStream()
                .map(d -> new DocumentCheck(d.path("evidenceVersionId").longValue(), d.path("needsSupplement").booleanValue(),
                        d.path("issues").valueStream().map(i -> new DocumentCheck.Issue(i.path("displayText").stringValue(),
                                i.path("status").stringValue(), JSON.writeValueAsString(i.path("evidence")))).toList()))
                .toList();
    }

    /**
     * 서류 종류(evidence_files.document_type)로 LLM이 서류별로 묶어 읽는 이름을 만든다. 같은 종류가 여럿이면 뒤에 번호를 붙인다.
     * 파일 이름(original_name)은 쓰지 않는다. 피해자가 올린 파일 이름에 실명이 들어 있을 수 있어서다.
     */
    static List<String> documentNames(List<String> documentTypes) {
        Map<String, Long> total = new HashMap<>();
        documentTypes.forEach(t -> total.merge(t, 1L, Long::sum));
        Map<String, Integer> seen = new HashMap<>();
        List<String> names = new ArrayList<>();
        for (String type : documentTypes) {
            int n = seen.merge(type, 1, Integer::sum);
            names.add(total.get(type) > 1 ? type + " " + n : type);
        }
        return names;
    }

    /** 분석 작업 request_data(넷이 같다): {"evidenceVersionIds":[..],"fragments":[[서류 버전, seq],...]} */
    static String requestData(List<Long> evidenceVersionIds, List<FragmentRef> table) {
        return JSON.writeValueAsString(requestMap(evidenceVersionIds, table));
    }

    private static Map<String, Object> requestMap(List<Long> evidenceVersionIds, List<FragmentRef> table) {
        List<long[]> pairs = table.stream().map(r -> new long[] {r.evidenceVersionId(), r.seq()}).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("evidenceVersionIds", evidenceVersionIds);
        data.put("fragments", pairs);
        return data;
    }

    /**
     * 담당자 요청 작업(EMP-06) request_data. 자동 작업 모양에 scope, instruction(마스킹 전 원문), baseAnalysisVersionId를 더한다.
     * baseAnalysisVersionId는 변경안 검토(직원-23)가 "전" 버전과 비교할 때 읽으려고 저장만 한다.
     */
    static String manualRequestData(List<Long> evidenceVersionIds, List<FragmentRef> table, AnalysisScope scope,
            String instruction, Long baseAnalysisVersionId) {
        Map<String, Object> data = requestMap(evidenceVersionIds, table);
        data.put("scope", scope.name());
        data.put("instruction", instruction);
        data.put("baseAnalysisVersionId", baseAnalysisVersionId);
        return JSON.writeValueAsString(data);
    }

    /** 담당자 요청문 원문. 자동 작업이거나 요청문이 없으면 null이다. */
    static String instruction(String requestData) {
        JsonNode instruction = JSON.readTree(requestData).path("instruction");
        return instruction.isString() ? instruction.stringValue() : null;
    }

    /** 담당자 요청 작업이 "전" 버전으로 고른 분석 결과 id. 자동 작업이거나 요청에 넣지 않았으면 null이다. */
    static Long baseAnalysisVersionId(String requestData) {
        JsonNode base = JSON.readTree(requestData).path("baseAnalysisVersionId");
        return base.isNumber() ? base.longValue() : null;
    }

    /** 요약 결과(SUMMARY analysis_data)의 checks[] */
    static List<SummaryCheck> checks(String analysisData) {
        return JSON.readTree(analysisData).path("checks").valueStream()
                .map(c -> new SummaryCheck(c.path("displayText").stringValue(), c.path("status").stringValue(),
                        JSON.writeValueAsString(c.path("evidence")))).toList();
    }

    static List<Long> evidenceVersionIds(String requestData) {
        return JSON.readTree(requestData).path("evidenceVersionIds").valueStream().map(JsonNode::longValue).toList();
    }

    static List<FragmentRef> fragmentTable(String requestData) {
        return JSON.readTree(requestData).path("fragments").valueStream()
                .map(p -> new FragmentRef(p.get(0).longValue(), p.get(1).intValue())).toList();
    }
}
