package com.withwon.integration.ai.service;

import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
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
import com.withwon.integration.ai.dto.PrecheckFieldsResult;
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
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 업로드한 신청서와 확인원이 올바른 서류인지 점검하는 판정(피해-27, 목적은 담당자의 보완 요청 줄이기). 작업 큐(AiJobService)를 모른다.
 * 입력은 서류의 OCR 줄, 마스킹된 글, 앱 입력뿐이다. 순서는 다른 서류 → 필수 칸 → 앱 입력과 비교다.
 *
 * <p>막는 기준은 코드로 가를 수 있는 것 둘이다. 다른 서류(서식 제목이 없고 분류가 다른 종류로 검증됨)와 필수 칸 없음.
 * 못 읽음은 큐가 읽기 결과로 정한다. 앱 입력과 값이 다른 것은 막지 않고 안내만 한다. 서류가 OCR을 잘못 읽었을 수도,
 * 피해자 말이 맞을 수도, 담당자가 봐야 할 일일 수도 있어서다.
 *
 * <p>제목은 줄 하나가 제목뿐일 때만 인정한다(공백은 무시). 신청서의 첨부서류 목록에 "사건사고사실확인원"이 있어 글에 들어 있는지로 보면
 * 확인원 자리에 올린 신청서가 통과한다. 제목이 안 보이면(촬영본 OCR 등) 분류(ClassifyService)로 가른다. 분류가 다시 해도 같은 이유로 실패하거나
 * 근거가 검증되지 않으면(거절, 형식 오류, 틀린 인용) 이 단계는 통과로 본다. 일시적 호출 실패는 큐가 다시 돌린다(transientFailure). 점검이 장애로 고객을 막지 않게 하려는 것이다.
 *
 * <p>필수 칸은 정규식(FormFieldExtractor)이 먼저 찾고, 못 찾은 칸이 있을 때만 PrecheckFieldsService가 LLM으로 채워졌는지 확인한다.
 * 확인되지 않은 칸은 막고, 확인 호출이 실패하거나 보낼 마스킹된 글이 없으면 막지 않고 점검 불가(UNAVAILABLE)로 넘긴다.
 *
 * <p>이체 비교는 서류의 이체(신청서 쪽마다 하나, 확인원 이체 묶음)와 고른 출금 거래를 받는 계좌별로 묶어서 한다. 서류의 금액이 그 계좌로 보낸
 * 합계이기 때문이다. 신청서의 시각은 그 계좌로 처음 보낸 거래와 분까지 맞춘다. 고른 거래가 없으면 이체와 피해금액 비교를 하지 않는다.
 * 은행 이름 규칙은 BankNames(거래 대조와 같음)다.
 */
@Service
public class UploadPrecheckService {

    /** 점검 규칙이 바뀌면 올린다. 작업 fingerprint에 들어가 옛 결과가 새 규칙으로 다시 돈다. */
    static final String RULES_VERSION = "precheck-v2";
    private static final List<DocumentType> TARGETS = List.of(DocumentType.RELIEF_APPLICATION, DocumentType.INCIDENT_CONFIRMATION);
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm");

    private final ClassifyService classifier;
    private final PrecheckFieldsService fieldChecker;

    public UploadPrecheckService(ClassifyService classifier, PrecheckFieldsService fieldChecker) {
        this.classifier = classifier;
        this.fieldChecker = fieldChecker;
    }

    /**
     * 판정과, 분류와 필수 칸 확인을 불렀으면 그 호출 기록(부른 순서). transientFailure는 LLM 호출이 일시적으로 실패해 점검하지 못한 경우의
     * 실패다(이때 verdict는 UNAVAILABLE). 큐가 재시도 횟수까지 작업을 다시 돌리고, 다 쓴 뒤에는 이 verdict로 끝낸다.
     */
    public record Checked(PrecheckVerdict verdict, List<LlmCall> calls, LlmFailure transientFailure) {

        Checked(PrecheckVerdict verdict, List<LlmCall> calls) {
            this(verdict, calls, null);
        }
    }

    /** 서류 한 곳이 적은 이체. 확인원은 시각이 없어 at이 null이다. */
    private record DocTransfer(String bank, String account, long amount, LocalDateTime at) {
    }

    /** 정규식이 못 찾은 필수 칸. label은 고객에게 알리는 이름이고 field는 LLM에 묻는 칸 이름이다(신청서는 이체 거래가 하나도 없는 것도 거래 금액 칸으로 묻는다). */
    private record Gap(String label, String field) {
    }

    /** 점검 대상 서류 종류인지(document_type 문자열) */
    public static boolean isTarget(String documentType) {
        return DocumentType.find(documentType).filter(TARGETS::contains).isPresent();
    }

    static List<String> targetNames() {
        return TARGETS.stream().map(DocumentType::name).toList();
    }

    /** 작업 fingerprint에 넣는 값. 점검 규칙과 분류, 필수 칸 확인 프롬프트가 바뀌면 달라진다. */
    static String inputVersion() {
        return RULES_VERSION + "\n" + ClassifyService.inputVersion() + "\n" + PrecheckFieldsService.inputVersion();
    }

    /** lines는 OCR 원문 줄이고 fragments는 그 줄을 마스킹한 것(분류에만 보낸다). type은 isTarget인 종류여야 한다. */
    public Checked check(DocumentType type, List<ReadLine> lines, List<EvidenceFragment> fragments, List<MaskLabel> labels,
            PrecheckAppInput app) {
        List<LlmCall> calls = List.of();
        // 서식 제목은 서류 이름과 같다(label)
        boolean hasTitle = lines.stream().anyMatch(l -> l.text().replace(" ", "").equals(type.label()));
        if (!hasTitle && fragments.stream().anyMatch(f -> f.maskedText() != null)) {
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

        List<Gap> gaps = new ArrayList<>();
        ReliefFormFields form = null;
        PoliceReportFields report = null;
        if (type == DocumentType.RELIEF_APPLICATION) {
            form = FormFieldExtractor.reliefForm(lines);
            addIfMissing(gaps, form.name(), PrecheckFieldsService.NAME, PrecheckFieldsService.NAME);
            addIfMissing(gaps, form.victimAccount(), PrecheckFieldsService.VICTIM_ACCOUNT, PrecheckFieldsService.VICTIM_ACCOUNT);
            if (form.transfers().isEmpty()) {
                gaps.add(new Gap("이체 거래", PrecheckFieldsService.AMOUNT));
            } else if (form.transfers().stream().anyMatch(t -> t.amount() == null)) {
                gaps.add(new Gap(PrecheckFieldsService.AMOUNT, PrecheckFieldsService.AMOUNT));
            }
        } else {
            report = FormFieldExtractor.policeReport(lines);
            addIfMissing(gaps, report.caseNumber(), PrecheckFieldsService.CASE_NUMBER, PrecheckFieldsService.CASE_NUMBER);
            addIfMissing(gaps, report.issuer(), PrecheckFieldsService.ISSUER, PrecheckFieldsService.ISSUER);
        }

        // 정규식이 못 찾은 칸만 LLM에 묻는다. 확인된 칸은 값이 없어 앱 입력과 비교하지 않는다.
        Set<String> confirmed = Set.of();
        if (!gaps.isEmpty()) {
            if (fragments.stream().noneMatch(f -> f.maskedText() != null)) {
                return new Checked(PrecheckVerdict.unavailable(), calls);
            }
            PrecheckFieldsResult asked = fieldChecker.check(type, gaps.stream().map(Gap::field).distinct().toList(), fragments, labels, lines);
            calls = Stream.concat(calls.stream(), asked.calls().stream()).toList();
            if (asked.failure() != null) {
                return new Checked(PrecheckVerdict.unavailable(), calls, asked.failure().retryable() ? asked.failure() : null);
            }
            confirmed = asked.filled();
        }
        Set<String> filled = confirmed;
        List<String> missing = gaps.stream().filter(g -> !filled.contains(g.field())).map(Gap::label).toList();
        if (!missing.isEmpty()) {
            String message = type.label() + "에서 다음 칸을 읽지 못했습니다: " + String.join(", ", missing)
                    + ". 사진이 흐리거나 잘렸다면 다시 올려 주세요.";
            return new Checked(blocked(PrecheckReason.MISSING_FIELDS, message), calls);
        }

        List<PrecheckMessage> notices = new ArrayList<>();
        if (form != null) {
            compareName(notices, type, form.name(), app);
            if (form.victimAccount() != null) {
                compareVictimAccount(notices, type, form.victimAccount(), app);
            }
            if (!confirmed.contains(PrecheckFieldsService.AMOUNT)) {
                compareTransfers(notices, type, form.transfers().stream().map(t -> new DocTransfer(value(t.bank()),
                        value(t.account()), t.amount().value(), value(t.at()))).toList(), app);
            }
        } else {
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

    private static void addIfMissing(List<Gap> gaps, Found<?> found, String label, String field) {
        if (found == null) {
            gaps.add(new Gap(label, field));
        }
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
            if (doc.amount() != sum) {
                notices.add(notice(PrecheckNotice.TRANSFER_AMOUNT_MISMATCH, "받는 계좌(" + doc.account() + ")로 보낸 금액이 "
                        + type.label() + "에는 " + won(doc.amount()) + ", 선택하신 거래의 합계는 " + won(sum) + "입니다."));
            }
            LocalDateTime first = group.stream().map(SelectedTransfer::at).min(LocalDateTime::compareTo).orElseThrow();
            if (doc.at() != null && !doc.at().truncatedTo(ChronoUnit.MINUTES).equals(first.truncatedTo(ChronoUnit.MINUTES))) {
                notices.add(notice(PrecheckNotice.TRANSFER_TIME_MISMATCH, "받는 계좌(" + doc.account() + ")로 처음 보낸 시각이 "
                        + type.label() + "에는 " + doc.at().format(AT) + ", 선택하신 거래에는 " + first.format(AT) + "입니다."));
            }
        }
        // 서류에서 못 읽은 계좌가 있으면 어느 거래가 빠졌는지 알 수 없다
        if (docs.stream().allMatch(d -> d.account() != null)) {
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
