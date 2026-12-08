package com.withwon.integration.ai.service;

import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.ReadLine;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Extracts application values from the uploaded forms and keeps uncertain answers explicit. */
public final class ApplicationEvidenceExtractor {
    private static final Pattern DATE = Pattern.compile("\\d{4}\\s*[.년/-]\\s*\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}\\s*[.일]?");
    private static final Pattern PHONE = Pattern.compile("01[016789][ -]?\\d{3,4}[ -]?\\d{4}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[a-zA-Z]{2,}");
    private static final Pattern UNAUTHORIZED = Pattern.compile(
            "(?:제\\s*가|본인\\s*이|신고인\\s*이|피해자\\s*가)\\s*(?:직접\\s*)?(?:(?:이체|송금|거래)(?:를|을)?\\s*)?"
            + "(?:하지|실행하지|승인하지|동의하지)\\s*않"
            + "|(?:제\\s*동의|본인\\s*동의|승인)\\s*없이|(?:본인|피해자|신고인)(?:도)?\\s*모르게"
            + "|무단\\s*(?:으로\\s*)?(?:[0-9,.]+\\s*(?:억|만|천)?\\s*원(?:이|을)?\\s*)?이체");
    private static final Pattern AUTHORIZED = Pattern.compile("직접\\s*(?:이체|송금)\\s*(?:했|하였|함|한\\s*(?:거래|내역)\\s*(?:임|입니다))"
            + "|(?:동의|승인)(?:했|하였|함)");
    private static final Pattern CLAUSES = Pattern.compile("(?<=[.!?])\\s+|(?<=했고|하였고|했고,|하였고,)\\s+");
    private static final Pattern RELIEF_NARRATIVE = Pattern.compile("^\\s*피해\\s*구제\\s*신청\\s*사유\\s*[:：]?\\s*");
    private static final Pattern POLICE_NARRATIVE_END = Pattern.compile("^(?:위와 같이|발급|용도|담당자|※|(?:접수|신고)\\s*(?:\\([^)]*\\))?\\s*(?:일시|일자)|[가-힣\\s]+경찰서\\s*장$)");
    private static final String ACCOUNT_HOLDER = "명의인";

    private ApplicationEvidenceExtractor() {}

    public record Transfer(String at, String bank, String account, String holder, long amount) {}
    public record Relief(String name, String birth, String mobile, String email, String address,
                         String debitBank, String debitAccount, String branch,
                         String refundBank, String refundAccount, String refundHolder,
                         String narrative, List<Transfer> transfers) {}
    public record Police(String agency, String reportDate, String reportNumber, String narrative,
                         String debitAccount, List<Transfer> singleTransfers) {}

    public static Relief relief(List<ReadLine> lines) {
        var fields = FormFieldExtractor.reliefForm(lines);
        List<ReadLine> first = lines.stream().filter(line -> line.page() == 1).toList();
        List<ReadLine> cells = first.stream().flatMap(line -> FormFieldExtractor.reliefCells(line).stream()).toList();
        String birth = date(next(first, "생년월일", DATE));
        String mobile = next(first, "휴대전화번호", PHONE);
        String email = next(first, "전자우편주소", EMAIL);
        String address = next(first, "주소", Pattern.compile(".*(?:[시군구]|로|길)\\s+.*"));
        String branch = next(first, "개설점포", Pattern.compile("[가-힣A-Za-z0-9 ]+(?:지점|센터|점)"));
        List<ReadLine> holders = cells.stream().filter(line -> label(line).equals(ACCOUNT_HOLDER)).toList();
        var refund = holders.size() < 3 ? List.<ReadLine>of() : cells.stream()
                .filter(line -> FormFieldExtractor.sameRow(line, holders.get(2))).toList();
        String refundBank = next(refund, "금융회사등", Pattern.compile("[가-힣A-Za-z]*(?:은행|뱅크|금고|농협|우체국|증권)"));
        String refundAccount = refund.stream().map(ReadLine::text)
                .map(text -> firstMatch(FormFieldExtractor.ACCOUNT, text))
                .filter(value -> !value.isBlank()).findFirst().orElse("");
        String refundHolder = next(refund, ACCOUNT_HOLDER, FormFieldExtractor.NAME);
        String narrative = section(first, RELIEF_NARRATIVE, Pattern.compile("^(?:※|「전기통신|신청인|첨부\\s*서류|수수료)"));
        var transfers = fields.transfers().stream().filter(item -> item.amount() != null)
                .map(item -> new Transfer(value(item.at()), value(item.bank()), value(item.account()),
                        value(item.holder()), item.amount().value())).distinct().toList();
        return new Relief(value(fields.name()), birth, mobile, email, address, value(fields.victimBank()),
                value(fields.victimAccount()), branch, refundBank, refundAccount, refundHolder, narrative, transfers);
    }

    public static Police police(List<ReadLine> lines) {
        var fields = FormFieldExtractor.policeReport(lines);
        String issuer = agencyOf(value(fields.issuer()));
        String date = reportDate(lines);
        if (date.isBlank()) date = date(next(lines, "신고일", DATE));
        if (date.isBlank()) date = date(next(lines, "접수일", DATE));
        var singleTransfers = fields.transfers().stream().filter(item -> item.count() == 1 && item.amount() > 0)
                .map(item -> new Transfer("", item.bank(), item.account(), item.holder(), item.amount())).distinct().toList();
        return new Police(issuer, date, value(fields.caseNumber()),
                section(lines, FormFieldExtractor.POLICE_NARRATIVE, POLICE_NARRATIVE_END), value(fields.victimAccount()), singleTransfers);
    }

    /** 발급 기관(예: 대전유성누리경찰서장)에서 수사기관 이름을 만든다. 끝의 "장"을 뗀다. */
    public static String agencyOf(String issuer) {
        return issuer.replaceFirst("장$", "");
    }

    /** "접수(신고)일시" 처럼 라벨 줄과 값 줄이 나뉘어 읽히면 라벨 다음 줄에서 날짜를 읽는다. */
    private static String reportDate(List<ReadLine> lines) {
        for (int index = 0; index < lines.size(); index++) {
            String text = lines.get(index).text();
            if (!text.matches(".*(?:신고|접수)\\s*(?:\\(\\s*(?:신고|접수)\\s*\\))?\\s*(?:일시|일자|일)\\s*[:：]?.*")) continue;
            String date = date(text);
            if (date.isBlank() && index + 1 < lines.size()) date = date(lines.get(index + 1).text());
            if (!date.isBlank()) return date;
        }
        return "";
    }

    public static List<Transfer> policeTransfersFor(Relief relief, Police police) {
        String debit = AccountNumbers.digits(relief.debitAccount());
        if (debit.isBlank() || police.reportNumber().isBlank() || !debit.equals(AccountNumbers.digits(police.debitAccount()))) {
            return List.of();
        }
        return police.singleTransfers();
    }

    public static List<Transfer> mergeTransfers(List<Transfer> primary, List<Transfer> additional) {
        var transfers = new ArrayList<>(primary);
        additional.forEach(transfer -> mergeTransfer(transfers, transfer));
        return List.copyOf(transfers);
    }

    public static Relief combineReliefPages(List<Relief> files) {
        Relief primary = files.stream().max(Comparator.comparingInt(relief -> relief.transfers().size())).orElseThrow();
        String debit = AccountNumbers.digits(primary.debitAccount());
        var matching = files.stream().filter(relief -> relief.name().replaceAll("\\s+", "").equals(primary.name().replaceAll("\\s+", ""))
                && (relief.debitAccount().isBlank() || AccountNumbers.digits(relief.debitAccount()).equals(debit))).toList();
        var transfers = new ArrayList<>(primary.transfers());
        for (Relief file : matching) {
            for (Transfer transfer : file.transfers()) {
                mergeTransfer(transfers, transfer);
            }
        }
        String narrative = String.join(" ", matching.stream().map(Relief::narrative).filter(text -> !text.isBlank()).distinct().toList());
        Relief refund = primary.refundAccount().isBlank() ? matching.stream().filter(relief -> !relief.refundAccount().isBlank())
                .findFirst().orElse(primary) : primary;
        return new Relief(primary.name(), primary.birth(), primary.mobile(), primary.email(), primary.address(),
                primary.debitBank(), primary.debitAccount(), primary.branch(), refund.refundBank(), refund.refundAccount(),
                refund.refundHolder(), narrative, List.copyOf(transfers));
    }

    private static void mergeTransfer(List<Transfer> transfers, Transfer candidate) {
        if (transfers.contains(candidate)) return;
        var matches = transfers.stream().filter(transfer -> transfer.amount() == candidate.amount()
                && !candidate.account().isBlank() && AccountNumbers.digits(transfer.account()).equals(AccountNumbers.digits(candidate.account()))
                && (transfer.at().isBlank() || candidate.at().isBlank() || transfer.at().equals(candidate.at()))).toList();
        if (matches.size() == 1) {
            Transfer previous = matches.getFirst();
            if (previous.at().isBlank() && !candidate.at().isBlank()) transfers.set(transfers.indexOf(previous), candidate);
        } else if (matches.isEmpty()) {
            transfers.add(candidate);
        }
    }

    public static List<Transfer> unauthorized(List<Transfer> transfers, String... narratives) {
        return transfers.stream().filter(transfer ->
                transfers.stream().filter(item -> item.amount() == transfer.amount()).count() == 1
                && !hasEvidenceFor(transfer, AUTHORIZED, narratives)
                && hasEvidenceFor(transfer, UNAUTHORIZED, narratives)).toList();
    }

    private static boolean hasEvidenceFor(Transfer transfer, Pattern expression, String[] narratives) {
        return Arrays.stream(narratives).map(text -> text.replaceAll("\\s+", " ")).flatMap(CLAUSES::splitAsStream)
                .filter(clause -> expression.matcher(clause).find())
                .anyMatch(clause -> {
                    var amounts = AmountNormalizer.find(clause).stream().map(AmountNormalizer.Amount::won).distinct().toList();
                    return amounts.size() == 1 && amounts.getFirst() == transfer.amount();
                });
    }

    public static String date(String value) {
        String match = firstMatch(DATE, value);
        return match.isBlank() ? "" : Objects.toString(TimeNormalizer.date(match, 0), "");
    }

    public static String recognizedAt(String narrative) {
        var pattern = Pattern.compile("((?:오전|오후)\\s*\\d{1,2}시(?:\\s*\\d{1,2}분)?|\\d{2}:\\d{2})\\s*(?:경|쯤|에)?\\s*(?:이체|거래|피해|사기)(?: 사실|임)?(?:을|를)?\\s*(?:알게|확인|인지)");
        var time = pattern.matcher(narrative);
        if (!time.find()) return "";
        String day = DATE.matcher(narrative.substring(0, time.start())).results().map(match -> date(match.group()))
                .filter(value -> !value.isBlank()).reduce((first, last) -> last).orElse("");
        var parsed = TimeNormalizer.time(time.group(1));
        return day.isBlank() || parsed == null ? "" : LocalDateTime.of(LocalDate.parse(day), parsed).toString();
    }

    private static String value(Found<?> found) {
        return found == null ? "" : found.value().toString();
    }

    private static String label(ReadLine line) {
        return line.text().replaceAll("[\\s:：]", "");
    }

    private static String next(List<ReadLine> lines, String key, Pattern pattern) {
        for (int index = 0; index < lines.size(); index++) {
            ReadLine line = lines.get(index);
            if (!label(line).startsWith(key)) continue;
            String inline = firstMatch(pattern, line.text().replaceFirst("^\\s*" + key + "\\s*[:：]?\\s*", ""));
            if (!inline.isBlank()) return inline;
            for (int right = index + 1; right < lines.size() && right <= index + 3; right++) {
                ReadLine candidate = lines.get(right);
                if (candidate.bbox().x() <= line.bbox().x() || !FormFieldExtractor.sameRow(line, candidate)) continue;
                if (FormFieldExtractor.isLabel(candidate.text())) break;
                String match = firstMatch(pattern, candidate.text());
                if (!match.isBlank()) return match;
            }
        }
        return "";
    }

    private static String section(List<ReadLine> lines, Pattern heading, Pattern end) {
        var content = new ArrayList<String>();
        boolean foundHeading = false;
        for (ReadLine line : lines) {
            String text = line.text().strip();
            if (!foundHeading) {
                var match = heading.matcher(text);
                if (!match.find()) continue;
                foundHeading = true;
                text = text.substring(match.end());
            } else {
                // "사고개요"와 "(신고내용)"처럼 제목이 두 줄로 나뉘어 읽히면 둘째 제목도 본문에서 뺀다.
                var again = heading.matcher(text);
                if (again.find()) text = text.substring(again.end());
            }
            if (end.matcher(text).find()) break;
            if (!text.isBlank()) content.add(text);
        }
        return String.join(" ", content);
    }

    private static String firstMatch(Pattern pattern, String text) {
        var matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group().strip() : "";
    }
}
