package com.withwon.integration.ai.service;

import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.client.LlmClient;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.TransferFindResult;
import com.withwon.integration.ai.service.AmountNormalizer.Amount;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 서류에 적힌 이체를 LLM이 받는 계좌별로 찾고, 코드가 검증해 통과한 것만 돌려준다. 코드 정규식(FormFieldExtractor)이 놓친 이체를 채우려고
 * 사전 점검(UploadPrecheckService)이 부른다. 값은 코드가 먼저 읽고, LLM은 코드가 놓친 이체가 적힌 곳을 찾을 뿐이다(정리는 AI, 규칙과 계산은 코드).
 *
 * <p>LLM에는 계좌가 가명 라벨([받은계좌n])로만 나가서 돌려줄 수 있는 것은 사건의 받은 계좌뿐이다. 그래서 고른 거래의 받는 계좌가 서류 글에 없으면
 * 불러도 찾을 것이 없다(부를지는 UploadPrecheckService가 정한다).
 *
 * <p>LLM 답은 그대로 믿지 않는다. 항목마다 근거가 검증되고(LlmTask.Run.check), 계좌 라벨이 라벨 표에서 고른 거래의 계좌로 풀리고,
 * 금액을 AmountNormalizer로 읽을 수 있고 근거 인용문 안에 있어야 한다. 은행은 LLM에서 받지 않고 고른 거래의 은행을 쓴다. 통과하지 못한 항목은 버린다.
 * 실패는 분류와 같다. 일시적 실패는 호출한 쪽이 큐로 다시 돌리고, 거절과 형식 오류는 이체 없이 끝난다.
 */
@Service
public class TransferFindService {

    public static final String PROMPT_VERSION = "transfer-find-v1";

    static final String SYSTEM = """
            너는 보이스피싱 피해구제 심사를 돕는 정리 담당이다. 아래 근거 조각은 서류 하나에서 읽은 글이다. 이 서류에 적힌 이체를 받는 계좌별로 모두 찾아라.
            """ + LlmTask.READING_RULES + """
            - 서류에 적힌 대로만 써라. 적히지 않은 이체를 만들거나 금액을 더하고 나누지 마라.
            - account에는 받는 계좌의 이름표를 그대로 써라(예: [받은계좌3]). 이름표가 없는 계좌는 적지 마라.
            - amount에는 그 계좌로 보낸 금액을 서류에 적힌 표현 그대로 써라. 한 계좌로 여러 번 보냈으면 서류가 적은 합계를 써라.
            - evidence에는 그 계좌로 보낸 금액이 적힌 곳을 하나의 조각에서 인용문으로 대라. 계좌 이름표와 금액이 함께 들어가게 옮겨라.
            - 이체가 적혀 있지 않으면 빈 목록으로 답하라.
            JSON 하나로만 답하라:
            {"transfers": [{"account": "[받은계좌3]", "amount": "3,000,000원", "evidence": [{"fragmentId": 123, "quote": "조각 글에서 옮긴 부분"}]}]}""";

    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["transfers"],
             "properties": {"transfers": {"type": "array", "items": {
               "type": "object", "additionalProperties": false, "required": ["account", "amount", "evidence"],
               "properties": {"account": {"type": "string"}, "amount": {"type": "string"}, "evidence": %s}}}}}"""
            .formatted(LlmTask.EVIDENCE_SCHEMA);

    private final LlmClient llm;

    public TransferFindService(LlmClient llm) {
        this.llm = llm;
    }

    /** 마스킹에 실패한 fragment(maskedText null)는 LlmTask가 보내지 않는다. selected는 사건에 고른 출금 거래다. */
    public TransferFindResult find(List<EvidenceFragment> fragments, List<MaskLabel> labels, List<SelectedTransfer> selected) {
        LlmTask.Run run = new LlmTask(llm, SYSTEM, SCHEMA, PROMPT_VERSION, TransferFindService::shapeErrors)
                .run(fragments, labels);
        if (run.answer() == null) {
            return new TransferFindResult(List.of(), run.failure(), run.calls());
        }
        List<FoundTransfer> found = run.answer().path("transfers").valueStream()
                .map(item -> verified(run, item, selected)).flatMap(Optional::stream).toList();
        return new TransferFindResult(found, null, run.calls());
    }

    private static Optional<FoundTransfer> verified(LlmTask.Run run, JsonNode item, List<SelectedTransfer> selected) {
        String label = item.path("account").stringValue();
        String account = run.linker().display(label);
        // 풀리지 않은 라벨(보내지 않은 라벨, 라벨이 아닌 계좌 표기)은 display가 그대로 돌려준다
        if (account.equals(label)) {
            return Optional.empty();
        }
        Optional<SelectedTransfer> chosen = selected.stream().filter(t -> t.account() != null
                && AccountNumbers.digits(t.account()).equals(AccountNumbers.digits(account))).findFirst();
        FindingText amount = run.check(item, "amount");
        List<Amount> amounts = AmountNormalizer.find(amount.text());
        if (chosen.isEmpty() || amount.status() != EvidenceStatus.VERIFIED || amounts.size() != 1
                || !inQuote(amount.evidence(), amounts.getFirst().won())) {
            return Optional.empty();
        }
        return Optional.of(new FoundTransfer(chosen.get().bank(), account, amounts.getFirst().won(),
                amount.evidence().getFirst().fragmentId().intValue()));
    }

    /** 금액이 근거 인용문에 있는가. check는 조각 전체에서 금액을 찾아서, 다른 곳에 있는 금액을 근거로 삼지 않게 인용문으로 좁힌다. */
    private static boolean inQuote(List<Evidence> evidence, long won) {
        return evidence.stream().anyMatch(e -> AmountNormalizer.find(e.maskedQuote()).stream().anyMatch(a -> a.won() == won));
    }

    private static List<String> shapeErrors(JsonNode root) {
        List<String> errors = new ArrayList<>();
        if (!root.path("transfers").isArray()) {
            errors.add("transfers 배열이 없음");
            return errors;
        }
        List<JsonNode> items = root.path("transfers").valueStream().toList();
        for (int i = 0; i < items.size(); i++) {
            String at = "transfers[" + i + "]";
            JsonNode account = items.get(i).path("account");
            if (!account.isString() || account.stringValue().isBlank()) {
                errors.add(at + ".account는 빈 칸이 아닌 문자열이어야 함");
            }
            LlmTask.itemErrors(items.get(i), "amount", at, errors);
        }
        return errors;
    }
}
