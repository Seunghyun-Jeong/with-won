package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.ReadLine;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Extracts application values from the uploaded forms and keeps uncertain answers explicit. */
public final class ApplicationEvidenceExtractor {
    private static final Pattern DATE = Pattern.compile("\\d{4}\\s*[.년/-]\\s*\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}\\s*[.일]?");
    private static final Pattern PHONE = Pattern.compile("01[016789][ -]?\\d{3,4}[ -]?\\d{4}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[a-zA-Z]{2,}");
    private static final Pattern UNAUTHORIZED = Pattern.compile(
            "(?:제가|본인이|신고인이|피해자가)\\s*(?:직접\\s*)?(?:이체를\\s*)?(?:하지|실행하지|승인하지|동의하지)\\s*않"
            + "|(?:제\\s*동의|본인\\s*동의|승인)\\s*없이|무단\\s*(?:으로\\s*)?이체");
    private static final Pattern AUTHORIZED = Pattern.compile("직접\\s*(?:이체|송금)(?:했|하였|한|함)"
            + "|(?:동의|승인)(?:했|하였|함)");
    private static final Pattern CLAUSES = Pattern.compile("[\\n]|(?<=[.!?])\\s+|(?<=했고|하였고|했고,|하였고,)\\s+");
    private static final String ACCOUNT_HOLDER = "명의인";

    private ApplicationEvidenceExtractor() {}

    public record Transfer(String at, String bank, String account, String holder, long amount) {}
    public record Relief(String name, String birth, String mobile, String email, String address,
                         String debitBank, String debitAccount, String branch,
                         String refundBank, String refundAccount, String refundHolder,
                         String narrative, List<Transfer> transfers) {}
    public record Police(String agency, String reportDate, String reportNumber, String narrative) {}

    public static Relief relief(List<ReadLine> lines) {
        var fields = FormFieldExtractor.reliefForm(lines);
        List<ReadLine> first = lines.stream().filter(line -> line.page() == 1).toList();
        String birth = date(next(first, "생년월일", DATE));
        String mobile = next(first, "휴대전화번호", PHONE);
        String email = next(first, "전자우편주소", EMAIL);
        String address = next(first, "주소", Pattern.compile(".*(?:[시군구]|로|길)\\s+.*"));
        String branch = next(first, "개설점포", Pattern.compile("[가-힣A-Za-z0-9 ]+(?:지점|센터|점)"));
        List<ReadLine> holders = first.stream().filter(line -> label(line).equals(ACCOUNT_HOLDER)).toList();
        var refund = holders.size() < 3 ? List.<ReadLine>of() : first.stream()
                .filter(line -> FormFieldExtractor.sameRow(line, holders.get(2))).toList();
        String refundBank = next(refund, "금융회사등", Pattern.compile("[가-힣A-Za-z]*(?:은행|뱅크|금고|농협|우체국|증권)"));
        String refundAccount = refund.stream().map(ReadLine::text)
                .map(text -> firstMatch(FormFieldExtractor.ACCOUNT, text))
                .filter(value -> !value.isBlank()).findFirst().orElse("");
        String refundHolder = next(refund, ACCOUNT_HOLDER, FormFieldExtractor.NAME);
        String narrative = section(first, "피해구제신청사유", Pattern.compile("^(?:※|「전기통신|신청인|첨부서류|수수료)"));
        var transfers = fields.transfers().stream().filter(item -> item.amount() != null)
                .map(item -> new Transfer(value(item.at()), value(item.bank()), value(item.account()),
                        value(item.holder()), item.amount().value())).distinct().toList();
        return new Relief(value(fields.name()), birth, mobile, email, address, value(fields.victimBank()),
                value(fields.victimAccount()), branch, refundBank, refundAccount, refundHolder, narrative, transfers);
    }

    public static Police police(List<ReadLine> lines) {
        var fields = FormFieldExtractor.policeReport(lines);
        String issuer = value(fields.issuer()).replaceFirst("장$", "");
        String date = lines.stream().map(ReadLine::text).filter(line -> line.matches(".*(?:신고|접수)\\s*(?:일시|일자|일)\\s*[:：]?.*"))
                .map(ApplicationEvidenceExtractor::date).filter(value -> !value.isBlank()).findFirst().orElse("");
        if (date.isBlank()) date = date(next(lines, "신고일", DATE));
        return new Police(issuer, date, value(fields.caseNumber()),
                section(lines, "(신고내용)", Pattern.compile("^(?:위와 같이|발급|용도|담당자|※)")));
    }

    public static List<Transfer> unauthorized(List<Transfer> transfers, String... narratives) {
        return transfers.stream().filter(transfer ->
                transfers.stream().filter(item -> item.amount() == transfer.amount()).count() == 1
                && !hasEvidenceFor(transfer, AUTHORIZED, narratives)
                && hasEvidenceFor(transfer, UNAUTHORIZED, narratives)).toList();
    }

    private static boolean hasEvidenceFor(Transfer transfer, Pattern expression, String[] narratives) {
        return Arrays.stream(narratives).flatMap(CLAUSES::splitAsStream)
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

    private static String section(List<ReadLine> lines, String heading, Pattern end) {
        return lines.stream().dropWhile(line -> !label(line).startsWith(heading)).skip(1)
                .map(ReadLine::text).takeWhile(text -> !end.matcher(text).find()).collect(Collectors.joining(" ")).strip();
    }

    private static String firstMatch(Pattern pattern, String text) {
        var matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group().strip() : "";
    }
}
