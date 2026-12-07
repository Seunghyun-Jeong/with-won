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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
 * <p>이체 비교는 서류의 이체(신청서 쪽마다 하나, 확인원 이체 묶음)와 고른 출금 거래를 받는 계좌별로 묶어서 한다. 서류의 금액이 그 계좌로 보낸
 * 합계이기 때문이다. 신청서의 시각은 그 계좌로 처음 보낸 거래와 분까지 맞춘다. 고른 거래가 없으면 이체와 피해금액 비교를 하지 않는다.
 * 서류에서 못 읽은 값(금액, 계좌, 이체 전체)은 비교에서 빼고, 못 읽은 계좌가 있으면 어느 거래가 빠졌는지 알 수 없어 "서류에 없음" 안내도 하지 않는다.
 * 은행 이름 규칙은 BankNames(거래 대조와 같음)다.
 */
@Service
public class UploadPrecheckService {

    /** 점검 규칙이 바뀌면 올린다. 작업 fingerprint에 들어가 옛 결과가 새 규칙으로 다시 돈다. */
    static final String RULES_VERSION = "precheck-v3";
    private static final List<DocumentType> TARGETS = CustomerApplicationPreviewService.REQUIRED_DOCUMENTS;
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm");

    private final ClassifyService classifier;

    public UploadPrecheckService(ClassifyService classifier) {
        this.classifier = classifier;
    }

    /**
     * 판정과, 분류를 불렀으면 그 호출 기록. transientFailure는 LLM 호출이 일시적으로 실패해 점검하지 못한 경우의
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

    /** 작업 fingerprint에 넣는 값. 점검 규칙과 분류 프롬프트가 바뀌면 달라진다. */
    static String inputVersion() {
        return RULES_VERSION + "\n" + ClassifyService.inputVersion();
    }

    /** lines는 OCR 원문 줄이고 fragments는 그 줄을 마스킹한 것(분류에만 보낸다). type은 isTarget인 종류여야 한다. */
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

        List<PrecheckMessage> notices = new ArrayList<>();
        if (type == DocumentType.RELIEF_APPLICATION) {
            ReliefFormFields form = FormFieldExtractor.reliefForm(lines);
            compareName(notices, type, form.name(), app);
            if (form.victimAccount() != null) {
                compareVictimAccount(notices, type, form.victimAccount(), app);
            }
            compareTransfers(notices, type, form.transfers().stream().map(t -> new DocTransfer(value(t.bank()),
                    value(t.account()), value(t.amount()), value(t.at()))).toList(), app);
        } else if (type == DocumentType.INCIDENT_CONFIRMATION) {
            PoliceReportFields report = FormFieldExtractor.policeReport(lines);
            compareName(notices, type, report.name(), app);
            compareTransfers(notices, type, report.transfers().stream()
                    .map(t -> new DocTransfer(t.bank(), t.account(), t.amount(), null)).toList(), app);
            compareDamage(notices, type, report.damageAmount(), app);
        }
        return new Checked(new PrecheckVerdict(PrecheckStatus.PASSED, List.of(), List.copyOf(notices)), calls);
    }

    private static PrecheckVerdict blocked(PrecheckReason reason, String message) {
        return new PrecheckVerdict(PrecheckStatus.BLOCKED, List.of(new PrecheckMessage(reason.name(), message)), List.of());
    }

    private static String wrongDocument(DocumentType uploaded, DocumentType seen) {
        String what = seen == DocumentType.EVIDENCE ? "다른 서류로 보입니다" : seen.label() + " 서류로 보입니다";
        return uploaded.label() + " 서류로 올리셨지만 " + what + ". 맞는 서류를 다시 올려 주세요.";
    }

    private static <T> T value(Found<T> found) {
        return found == null ? null : found.value();
    }

    private static void compareName(List<PrecheckMessage> notices, DocumentType type, Found<String> name, PrecheckAppInput app) {
        if (name != null && !name.value().replace(" ", "").equals(app.customerName().replace(" ", ""))) {
            notices.add(notice(PrecheckNotice.NAME_MISMATCH,
                    type.label() + "에 적힌 이름이 고객님 이름과 다릅니다. 본인 서류가 맞는지 확인해 주세요."));
        }
    }

    private static void compareVictimAccount(List<PrecheckMessage> notices, DocumentType type, Found<String> account,
            PrecheckAppInput app) {
        String digits = AccountNumbers.digits(account.value());
        if (app.customerAccounts().stream().noneMatch(a -> AccountNumbers.digits(a).equals(digits))) {
            notices.add(notice(PrecheckNotice.VICTIM_ACCOUNT_MISMATCH,
                    type.label() + "의 피해자 계좌가 고객님 계좌에 없습니다. 계좌번호를 확인해 주세요."));
        }
    }

    private static void compareTransfers(List<PrecheckMessage> notices, DocumentType type, List<DocTransfer> docs,
            PrecheckAppInput app) {
        if (app.selected().isEmpty()) {
            return;
        }
        Map<String, List<SelectedTransfer>> byAccount = new LinkedHashMap<>();
        for (SelectedTransfer t : app.selected()) {
            if (t.account() != null) {
                byAccount.computeIfAbsent(AccountNumbers.digits(t.account()), k -> new ArrayList<>()).add(t);
            }
        }
        for (DocTransfer doc : docs) {
            if (doc.account() == null) {
                continue;
            }
            String account = AccountNumbers.digits(doc.account());
            List<SelectedTransfer> group = byAccount.get(account);
            if (group == null) {
                notices.add(notice(PrecheckNotice.TRANSFER_ACCOUNT_MISMATCH,
                        type.label() + "의 받는 계좌가 선택하신 거래에 없습니다: " + doc.account()));
                continue;
            }
            String ledgerBank = group.getFirst().bank();
            if (doc.bank() != null && ledgerBank != null && !BankNames.same(doc.bank(), ledgerBank)) {
                notices.add(notice(PrecheckNotice.TRANSFER_BANK_MISMATCH, "받는 계좌(" + doc.account() + ")의 은행이 "
                        + type.label() + "에는 " + doc.bank() + ", 선택하신 거래에는 " + ledgerBank + "입니다."));
            }
            long sum = group.stream().mapToLong(SelectedTransfer::amount).sum();
            if (doc.amount() != null && doc.amount() != sum) {
                notices.add(notice(PrecheckNotice.TRANSFER_AMOUNT_MISMATCH, "받는 계좌(" + doc.account() + ")로 보낸 금액이 "
                        + type.label() + "에는 " + won(doc.amount()) + ", 선택하신 거래의 합계는 " + won(sum) + "입니다."));
            }
            LocalDateTime first = group.stream().map(SelectedTransfer::at).min(LocalDateTime::compareTo).orElseThrow();
            if (doc.at() != null && !doc.at().truncatedTo(ChronoUnit.MINUTES).equals(first.truncatedTo(ChronoUnit.MINUTES))) {
                notices.add(notice(PrecheckNotice.TRANSFER_TIME_MISMATCH, "받는 계좌(" + doc.account() + ")로 처음 보낸 시각이 "
                        + type.label() + "에는 " + doc.at().format(AT) + ", 선택하신 거래에는 " + first.format(AT) + "입니다."));
            }
        }
        // 서류에서 못 읽은 계좌가 있거나 이체를 하나도 못 읽었으면 어느 거래가 빠졌는지 알 수 없다
        if (!docs.isEmpty() && docs.stream().allMatch(d -> d.account() != null)) {
            Set<String> documented = docs.stream().map(d -> AccountNumbers.digits(d.account())).collect(Collectors.toSet());
            byAccount.forEach((account, group) -> {
                if (!documented.contains(account)) {
                    notices.add(notice(PrecheckNotice.TRANSFER_NOT_IN_DOCUMENT,
                            "선택하신 거래의 받는 계좌가 " + type.label() + "에 없습니다: " + group.getFirst().account()));
                }
            });
        }
    }

    private static void compareDamage(List<PrecheckMessage> notices, DocumentType type, Found<Long> damage, PrecheckAppInput app) {
        if (damage == null || app.selected().isEmpty()) {
            return;
        }
        long sum = app.selected().stream().mapToLong(SelectedTransfer::amount).sum();
        if (damage.value() != sum) {
            notices.add(notice(PrecheckNotice.DAMAGE_AMOUNT_MISMATCH, type.label() + "의 피해금액 " + won(damage.value())
                    + "이 선택하신 거래의 합계 " + won(sum) + "과 다릅니다."));
        }
    }

    private static PrecheckMessage notice(PrecheckNotice code, String message) {
        return new PrecheckMessage(code.name(), message);
    }

    private static String won(long amount) {
        return String.format("%,d원", amount);
    }
}
