package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.service.ApplicationDocumentCheck;
import com.withwon.customer.evidence.service.CustomerApplicationPreviewService;
import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.global.util.AccountNumbers;
import com.withwon.global.util.BankNames;
import com.withwon.integration.ai.dto.ClassifyResult;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.LlmCall;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.PoliceReportFields;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.PrecheckVerdict;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReliefFormFields;
import com.withwon.integration.ai.dto.TransferFindResult;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 업로드한 필수 서류(신분증, 신청서, 확인원)가 올바른 서류인지 점검하는 판정(피해-27, 목적은 담당자의 보완 요청 줄이기). 작업 큐(AiJobService)를 모른다.
 * 입력은 서류의 OCR 줄, 마스킹된 글, 앱 입력뿐이다. 순서는 다른 서류인지 → 앱 입력과 비교다.
 *
 * <p>막는 기준은 다른 서류(제목이 다른 종류이거나, 제목이 없고 분류가 다른 종류로 검증됨) 하나다. 못 읽음은 큐가 읽기 결과로 정한다.
 * 필수 칸을 못 읽은 것은 막지 않는다. 못 읽은 칸은 고객이 확인 화면에서 직접 채운다(UploadConfirmationService).
 * 앱 입력과 값이 다른 것도 막지 않고 안내만 한다. 서류가 OCR을 잘못 읽었을 수도, 피해자 말이 맞을 수도, 담당자가 봐야 할 일일 수도 있어서다.
 * 신분증은 앱 입력과 비교할 값이 없어 안내가 없다.
 *
 * <p>제목은 첫 쪽 위쪽(42%)의 제목 줄만 인정한다(ApplicationDocumentCheck.titleOf, 신분증은 주민등록증, 운전면허증, 여권 등). 신청서의 첨부서류 목록에
 * "사건사고사실확인원"이 있어 글에 들어 있는지로 보면 확인원 자리에 올린 신청서가 통과해서다. 제목이 올린 종류와 같으면 통과, 다른 종류면 분류 호출 없이
 * 바로 다른 서류로 막는다(빨리 알리려는 것이다). 제목이 안 보이면(촬영본 OCR 등) 분류(ClassifyService)로 가른다. 분류가 다시 해도 같은 이유로 실패하거나
 * 근거가 검증되지 않으면(거절, 형식 오류, 틀린 인용) 이 단계는 통과로 본다. 일시적 호출 실패는 큐가 다시 돌린다(transientFailure). 점검이 장애로 고객을 막지 않게 하려는 것이다.
 *
 * <p>이체 비교(transactionMismatches)의 규칙은 여기에 있지만 check가 아니라 조회(UploadPrecheckQueryService)가 매번 부른다. 고객이 칸을 고치거나
 * 고른 거래를 나중에 바꿔도 안내가 맞게 하려는 것이다. 그래서 읽은 값뿐 아니라 고객이 확인한 값(칸 key와 값 맵)도 같은 규칙으로 비교한다.
 * 이체 비교는 서류의 이체(신청서 쪽마다 하나, 확인원 이체 묶음)와 고른 출금 거래를 받는 계좌별로 묶어서 한다. 서류의 금액이 그 계좌로 보낸
 * 합계이기 때문이다. 서류마다는 자기가 적은 이체가 고른 거래와 맞는지만 보고, 고른 거래가 서류에 빠졌는지는 같은 종류 서류를 합쳐서 본다.
 * 신청서는 사기이용계좌마다, 또는 쪽마다 따로 올라와 한 장에 고른 거래가 모두 있지 않아서다. 신청서의 시각은 그 계좌로 처음 보낸 거래와 분까지 맞춘다. 고른 거래가 없으면 이체와 피해금액 비교를 하지 않는다.
 * 서류에서 못 읽은 값(금액, 계좌, 이체 전체)은 비교에서 빼고, 못 읽은 계좌가 있거나 이체를 못 읽은 서류가 있으면 어느 거래가 빠졌는지 알 수 없어 "서류에 없음" 안내도 하지 않는다.
 * 은행 이름 규칙은 BankNames(거래 대조와 같음)다.
 *
 * <p>신청서와 확인원의 이체는 코드(FormFieldExtractor)가 먼저 읽고, 코드가 놓친 것으로 보일 때만 LLM(TransferFindService)이 찾아 코드가 검증한 이체를 더한다.
 * 놓친 것으로 보는 때는 고른 거래의 받는 계좌 가운데 이 서류 글에는 적혀 있는데 코드가 읽은 이체에는 없는 것이 있을 때다. LLM에는 계좌가
 * 가명 라벨([받은계좌n])로만 나가서 돌려줄 수 있는 것은 고른 거래의 계좌뿐이다. 그래서 그 계좌가 글에 없는 서류(쪽마다 따로 올린 신청서의 다른 쪽)는
 * 불러도 찾을 것이 없어 부르지 않는다. 글에 적혔는지는 줄을 구분자 없이 이어 붙여 본다(OCR이 계좌를 줄 가운데서 끊기도 해서).
 */
@Service
public class UploadPrecheckService {

    /** 점검 규칙이 바뀌면 올린다. 작업 fingerprint에 들어가 옛 결과가 새 규칙으로 다시 돈다. */
    static final String RULES_VERSION = "precheck-v5";
    private static final List<DocumentType> TARGETS = CustomerApplicationPreviewService.REQUIRED_DOCUMENTS;

    private final ClassifyService classifier;
    private final TransferFindService transferFinder;

    public UploadPrecheckService(ClassifyService classifier, TransferFindService transferFinder) {
        this.classifier = classifier;
        this.transferFinder = transferFinder;
    }

    /**
     * 판정과, 분류와 이체 찾기를 불렀으면 그 호출 기록. transientFailure는 LLM 호출이 일시적으로 실패해 점검하지 못한 경우의
     * 실패다(이때 verdict는 UNAVAILABLE). 큐가 재시도 횟수까지 작업을 다시 돌리고, 다 쓴 뒤에는 이 verdict로 끝낸다.
     */
    public record Checked(PrecheckVerdict verdict, List<LlmCall> calls, LlmFailure transientFailure) {

        Checked(PrecheckVerdict verdict, List<LlmCall> calls) {
            this(verdict, calls, null);
        }
    }

    /** 서류 한 곳이 적은 이체. 못 읽은 값은 null이고, 확인원은 시각이 없어 at이 null이다. */
    private record DocTransfer(String bank, String account, Long amount, LocalDateTime at) {
    }

    /** 점검 대상 서류 종류인지(document_type 문자열) */
    public static boolean isTarget(String documentType) {
        return DocumentType.find(documentType).filter(TARGETS::contains).isPresent();
    }

    /**
     * 점검과 확인 대상 서류 버전인지. 앱이 제출 직전에 만들어 올리는 신청서 PDF는 고객이 쓴 서류가 아니라 뺀다.
     * 조회(UploadPrecheckQueryService)와 작업 생성(AiJobService)이 같은 판정을 쓴다.
     */
    public static boolean isTarget(EvidenceVersion version) {
        String type = version.getEvidenceFile().getDocumentType();
        return isTarget(type) && !(DocumentType.RELIEF_APPLICATION.name().equals(type)
                && CustomerApplicationPreviewService.isGeneratedRelief(version.getOriginalName()));
    }

    static List<String> targetNames() {
        return TARGETS.stream().map(DocumentType::name).toList();
    }

    /** 작업 fingerprint에 넣는 값. 점검 규칙과 분류, 이체 찾기 프롬프트가 바뀌면 달라진다. */
    static String inputVersion() {
        return RULES_VERSION + "\n" + ClassifyService.inputVersion() + "\n" + TransferFindService.PROMPT_VERSION;
    }

    /** lines는 OCR 원문 줄이고 fragments는 그 줄을 마스킹한 것(분류와 이체 찾기에만 보낸다). type은 isTarget인 종류여야 한다. */
    public Checked check(DocumentType type, List<ReadLine> lines, List<EvidenceFragment> fragments, List<MaskLabel> labels,
            PrecheckAppInput app) {
        List<LlmCall> calls = List.of();
        // 제목이 보이면 분류(LLM)를 부르지 않고 제목으로 바로 가른다. 서류 제목 판정의 주인은 ApplicationDocumentCheck다.
        DocumentType titled = ApplicationDocumentCheck.titleOf(lines);
        if (titled != null && titled != type) {
            return new Checked(blocked(PrecheckReason.WRONG_DOCUMENT, wrongDocument(type, titled)), calls);
        }
        if (titled == null && fragments.stream().anyMatch(f -> f.maskedText() != null)) {
            ClassifyResult classified = classifier.classify(fragments, labels);
            calls = classified.calls();
            if (classified.failure() != null && classified.failure().retryable()) {
                return new Checked(PrecheckVerdict.unavailable(), calls, classified.failure());
            }
            if (classified.failure() == null && classified.documentType() != type
                    && classified.reason().status() == EvidenceStatus.VERIFIED) {
                return new Checked(blocked(PrecheckReason.WRONG_DOCUMENT, wrongDocument(type, classified.documentType())), calls);
            }
        }

        List<FoundTransfer> found = List.of();
        if ((type == DocumentType.RELIEF_APPLICATION || type == DocumentType.INCIDENT_CONFIRMATION)
                && fragments.stream().anyMatch(f -> f.maskedText() != null) && transferMissed(type, lines, app.selected())) {
            TransferFindResult result = transferFinder.find(fragments, labels, app.selected());
            calls = Stream.concat(calls.stream(), result.calls().stream()).toList();
            if (result.failure() != null && result.failure().retryable()) {
                return new Checked(PrecheckVerdict.unavailable(), calls, result.failure());
            }
            found = result.transfers();
        }

        List<PrecheckMessage> notices = new ArrayList<>();
        if (type == DocumentType.RELIEF_APPLICATION) {
            ReliefFormFields form = FormFieldExtractor.reliefForm(lines);
            compareName(notices, type, form.name() == null ? null : form.name().value(), app);
            compareVictimAccount(notices, type, form.victimAccount() == null ? null : form.victimAccount().value(), app);
        } else if (type == DocumentType.INCIDENT_CONFIRMATION) {
            PoliceReportFields report = FormFieldExtractor.policeReport(lines);
            compareName(notices, type, report.name() == null ? null : report.name().value(), app);
        }
        return new Checked(new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.copyOf(notices), found), calls);
    }

    /** 고른 거래의 받는 계좌가 이 서류 글에는 적혀 있는데 코드가 읽은 이체에는 없는가(클래스 주석). */
    private static boolean transferMissed(DocumentType type, List<ReadLine> lines, List<SelectedTransfer> selected) {
        Map<String, String> values = new HashMap<>();
        ConfirmationFields.of(type, lines).forEach(f -> values.put(f.key(), f.value()));
        Set<String> read = transfersOf(values).stream().map(DocTransfer::account).filter(a -> a != null)
                .map(AccountNumbers::digits).collect(Collectors.toSet());
        Set<String> written = FormFieldExtractor.accountsIn(lines);
        return byAccount(selected).keySet().stream().anyMatch(a -> written.contains(a) && !read.contains(a));
    }

    private static PrecheckVerdict blocked(PrecheckReason reason, String message) {
        return new PrecheckVerdict(PrecheckStatus.BLOCKED, List.of(new PrecheckMessage(reason.name(), message)), List.of());
    }

    private static String wrongDocument(DocumentType uploaded, DocumentType seen) {
        String what = seen == DocumentType.EVIDENCE ? "다른 서류로 보입니다" : seen.label() + " 서류로 보입니다";
        return uploaded.label() + " 서류로 올리셨지만 " + what + ". 맞는 서류를 다시 올려 주세요.";
    }

    /** 읽은 값이든 고객이 확인한 값이든 같은 규칙으로 비교한다(조회가 확인한 서류에 다시 부른다). 값이 없거나 비면 비교하지 않는다. */
    static void compareName(List<PrecheckMessage> notices, DocumentType type, String name, PrecheckAppInput app) {
        if (name != null && !name.isBlank() && !name.replace(" ", "").equals(app.customerName().replace(" ", ""))) {
            notices.add(notice(PrecheckNotice.NAME_MISMATCH,
                    type.label() + "에 적힌 이름이 고객님 이름과 다릅니다. 본인 서류가 맞는지 확인해 주세요."));
        }
    }

    static void compareVictimAccount(List<PrecheckMessage> notices, DocumentType type, String account, PrecheckAppInput app) {
        if (account == null || account.isBlank()) {
            return;
        }
        String digits = AccountNumbers.digits(account);
        if (app.customerAccounts().stream().noneMatch(a -> AccountNumbers.digits(a).equals(digits))) {
            notices.add(notice(PrecheckNotice.VICTIM_ACCOUNT_MISMATCH,
                    type.label() + "의 피해자 계좌가 고객님 계좌에 없습니다. 계좌번호를 확인해 주세요."));
        }
    }

    /**
     * 같은 사건의 같은 종류 서류들(칸 key는 ConfirmationFields, 읽은 값이든 고객이 확인한 값이든)이 고른 거래와 맞지 않는지를 서류별로 돌려준다
     * (documents와 같은 순서). 어디가 다른지는 안내하지 않는다. 서류 자체의 이체가 고른 거래와 다르거나, 서류들을 합쳐도 고른 거래의 계좌가 빠졌으면 불일치다.
     */
    public static List<Boolean> transactionMismatches(DocumentType type, List<Map<String, String>> documents,
            List<SelectedTransfer> selected) {
        if (selected.isEmpty()) {
            return documents.stream().map(d -> false).toList();
        }
        List<List<DocTransfer>> transfers = documents.stream().map(UploadPrecheckService::transfersOf).toList();
        boolean missing = accountMissing(transfers, selected);
        List<Boolean> result = new ArrayList<>();
        for (int i = 0; i < documents.size(); i++) {
            boolean damageMismatch = type == DocumentType.INCIDENT_CONFIRMATION
                    && damageMismatch(amount(documents.get(i).get("damageAmount")), selected);
            result.add(missing || transfersMismatch(transfers.get(i), selected) || damageMismatch);
        }
        return result;
    }

    public static PrecheckMessage transactionMismatchNotice() {
        return notice(PrecheckNotice.TRANSACTION_MISMATCH, "선택한 거래와 이체내역이 맞지 않습니다.");
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** 고객이 쉼표를 넣어 적을 수 있어 숫자만 남긴다. 못 읽는 값은 null(비교하지 않음)이다. */
    private static Long amount(String value) {
        String digits = value == null ? "" : value.replaceAll("[,\\s]", "");
        return digits.matches("\\d{1,18}") ? Long.valueOf(digits) : null;
    }

    private static LocalDateTime at(String value) {
        try {
            return value == null ? null : LocalDateTime.parse(value.strip(), ConfirmationFields.AT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<DocTransfer> transfersOf(Map<String, String> values) {
        List<DocTransfer> docs = new ArrayList<>();
        for (int no = 1; values.containsKey("transfer" + no + "Account") || values.containsKey("transfer" + no + "Amount"); no++) {
            String prefix = "transfer" + no;
            docs.add(new DocTransfer(text(values.get(prefix + "Bank")), text(values.get(prefix + "Account")),
                    amount(values.get(prefix + "Amount")), at(values.get(prefix + "At"))));
        }
        return docs;
    }

    private static Map<String, List<SelectedTransfer>> byAccount(List<SelectedTransfer> selected) {
        Map<String, List<SelectedTransfer>> byAccount = new LinkedHashMap<>();
        for (SelectedTransfer t : selected) {
            if (t.account() != null) {
                byAccount.computeIfAbsent(AccountNumbers.digits(t.account()), k -> new ArrayList<>()).add(t);
            }
        }
        return byAccount;
    }

    /** 서류 한 장의 이체가 고른 거래와 맞지 않는지. 고른 거래가 서류에 빠졌는지는 보지 않는다(accountMissing). */
    private static boolean transfersMismatch(List<DocTransfer> docs, List<SelectedTransfer> selected) {
        Map<String, List<SelectedTransfer>> byAccount = byAccount(selected);
        for (DocTransfer doc : docs) {
            if (doc.account() == null) {
                continue;
            }
            List<SelectedTransfer> group = byAccount.get(AccountNumbers.digits(doc.account()));
            if (group == null) {
                return true;
            }
            String ledgerBank = group.getFirst().bank();
            if (doc.bank() != null && ledgerBank != null && !BankNames.same(doc.bank(), ledgerBank)) {
                return true;
            }
            long sum = group.stream().mapToLong(SelectedTransfer::amount).sum();
            if (doc.amount() != null && doc.amount() != sum) {
                return true;
            }
            LocalDateTime first = group.stream().map(SelectedTransfer::at).min(LocalDateTime::compareTo).orElseThrow();
            if (doc.at() != null && !doc.at().truncatedTo(ChronoUnit.MINUTES).equals(first.truncatedTo(ChronoUnit.MINUTES))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 서류들을 합쳐도 고른 거래의 받는 계좌가 빠졌는지. 신청서는 사기이용계좌마다 또는 쪽마다 따로 올라와 한 장만으로는 알 수 없어서 합쳐 본다.
     * 못 읽은 계좌가 있거나 이체를 하나도 못 읽은 서류가 있으면 어느 거래가 빠졌는지 알 수 없다.
     */
    private static boolean accountMissing(List<List<DocTransfer>> documents, List<SelectedTransfer> selected) {
        List<DocTransfer> all = documents.stream().flatMap(List::stream).toList();
        if (documents.isEmpty() || documents.stream().anyMatch(List::isEmpty) || all.stream().anyMatch(d -> d.account() == null)) {
            return false;
        }
        Set<String> documented = all.stream().map(d -> AccountNumbers.digits(d.account())).collect(Collectors.toSet());
        return !documented.containsAll(byAccount(selected).keySet());
    }

    private static boolean damageMismatch(Long damage, List<SelectedTransfer> selected) {
        if (damage == null) {
            return false;
        }
        return damage != selected.stream().mapToLong(SelectedTransfer::amount).sum();
    }

    private static PrecheckMessage notice(PrecheckNotice code, String message) {
        return new PrecheckMessage(code.name(), message);
    }
}
