package com.withwon.integration.ai.service;

import com.withwon.customer.evidence.service.ApplicationDocumentCheck;
import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.IdCardFields;
import com.withwon.integration.ai.dto.PoliceReportFields;
import com.withwon.integration.ai.dto.PoliceReportFields.PoliceTransfer;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReliefFormFields;
import com.withwon.integration.ai.dto.ReliefFormFields.ReliefFormTransfer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 피해구제신청서와 사건사고사실확인원의 OCR 줄에서 값을 코드(위치와 정규식)만으로 뽑는다. LLM을 부르지 않는다.
 * 규칙은 김우리 서류 5개와 과거 사건 25건(신청서 33파일, 확인원 27파일)으로 검증했고, 한계는 FormFieldExtractorSamplesTest에 있다.
 * 못 찾은 값은 null이고 기본값으로 채우지 않는다. 줄 번호(seq)는 ReadLine 목록 순서(1부터)다.
 *
 * <p>신청서는 줄의 위치로 읽는다. 쪽마다 사기이용계좌가 한 곳이고, "명의인" 라벨을 세로로 놓으면 첫째가 피해자 계좌,
 * 둘째가 사기이용계좌, 셋째가 환급계좌다. 같은 행 판정은 세로 가운데 차이가 두 줄 높이 중 큰 값보다 작은 것이다.
 * 촬영본은 기울어 같은 행의 줄도 y가 어긋나서 엄격하게 묶으면 이름이 33파일 중 29개만 맞았다.
 *
 * <p>확인원은 줄의 위치를 쓰지 않고 읽는 순서 그대로 쓴다. 세로 위치로 다시 정렬하면 사고개요 줄 순서가 깨진다.
 * 줄이 낱말 가운데서 끊기므로("KB국|민은행", "3|,500,000원") 사고개요는 공백 없이 이어 붙여 읽는다.
 * 금액은 AmountNormalizer, 시각과 날짜는 TimeNormalizer가 읽는다.
 *
 * <p>신분증은 주민등록번호가 보이는 줄에서 생년월일을 계산하고({@link #birthDateOf}, 일곱째 자리 1, 2, 5, 6은 1900년대, 3, 4, 7, 8은 2000년대),
 * 그 줄 앞의 이름 모양 줄을 성명으로, 뒤의 날짜만 있는 줄을 발급일로 읽는다. 주민번호 자체는 결과에 담지 않는다.
 */
public final class FormFieldExtractor {

    static final Pattern ACCOUNT = Pattern.compile("\\d{2,6}(?:\\s*[-–]\\s*\\d{1,8}){1,3}");
    private static final Pattern BANK = Pattern.compile("^[가-힣A-Za-z]*(은행|뱅크|금고|농협|우체국|증권)$");
    static final Pattern NAME = Pattern.compile("^[가-힣]{2,5}$");
    // 촬영본은 "2026."과 "11. 18. 15:10"처럼 두 줄로 나뉘므로 줄을 이은 글에서 찾는다.
    private static final Pattern DATE_TIME = Pattern.compile("(\\d{4}\\s*[.년/-]\\s*\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}[.일]?)\\s*(\\d{1,2}\\s*:\\s*\\d{2})");
    private static final Pattern ISSUE_NUMBER = Pattern.compile("제\\d{4}-\\d+호");
    private static final Pattern ISSUER = Pattern.compile("[가-힣]+(?:\\s+[가-힣]+){0,4}\\s*경찰서\\s*장");
    // "사건"이 "접수번호"와 다른 줄로 나뉘는 서류가 있어 "사건"은 요구하지 않는다.
    private static final Pattern CASE_NUMBER_VALUE = Pattern.compile("\\d{4}-\\d{4,6}");
    private static final Pattern CASE_NUMBER = Pattern.compile("(?:접\\s*수|사\\s*건)\\s*번\\s*호\\s*[:：]?\\s*"
            + "(?:[가-힣]+(?:\\s+[가-힣]+){0,4}\\s*경찰서\\s*)?(" + CASE_NUMBER_VALUE + ")");
    private static final Pattern RELIEF_CELL_LABEL = Pattern.compile("성\\s*명|명\\s*의\\s*인|금융\\s*회사\\s*등|개설\\s*점포"
            + "|생년\\s*월일|휴대\\s*전화\\s*번호|전자\\s*우편\\s*주소|주소|계좌\\s*번호");
    private static final Pattern BANK_ACCOUNT_ROW = Pattern.compile("(?:([가-힣A-Za-z]*(?:은행|뱅크|금고|농협|우체국|증권))\\s*)?(" + ACCOUNT + ")");
    // 김우리 신청서와 확인원 서식의 칸 이름 중 이름 모양(한글 2~5자)에 걸리는 것. 값 칸이 비면 오른쪽의 이 줄이 값으로 잘못 읽히므로 값 후보에서 뺀다.
    // "예금주"는 사기이용계좌 쪽 OCR에서 라벨처럼 쓰여 같이 둔다.
    private static final Set<String> LABELS = Set.of("성명", "생년월일", "주소", "전화번호", "명의인", "신청인", "피해자", "접수번호", "접수일자",
            "개설점포", "금융회사등", "자산종류", "계정정보", "수량", "일시", "신청내용", "첨부서류", "피해일시", "피해장소", "피해상황",
            "사고개요", "용도", "담당자", "처리기간", "수수료", "안내사항", "예금주");
    // 뒷자리는 일곱째 자리까지만 본다. 마스킹된 서류도 읽히게 하고 주민번호 전체를 쥐고 있지 않으려는 것이다.
    private static final Pattern RRN = Pattern.compile("(\\d{6})\\s*-\\s*(\\d)");
    // 연도는 네 자리여야 한다(TimeNormalizer.date는 연도가 없어도 읽어서 여기서 막는다).
    private static final Pattern FULL_DATE = Pattern.compile("\\d{4}\\s*[년.\\-/]\\s*\\d{1,2}\\s*[월.\\-/]\\s*\\d{1,2}\\s*[일.]?");
    private static final Pattern DAMAGE = Pattern.compile("금\\s*([\\d,]+원)");
    static final Pattern POLICE_NARRATIVE = Pattern.compile("^\\s*\\(?\\s*(?:신\\s*고\\s*내\\s*용|사\\s*고\\s*개\\s*요)\\s*\\)?\\s*[:：]?\\s*");
    private static final Pattern VICTIM_ACCOUNT = Pattern.compile("계좌\\((\\d[\\d-]+\\d)\\)");
    // OCR이 "예금주" 앞 "(" 를 빠뜨리기도 해서 선택으로 둔다.
    // 금액 앞 "금"은 확인원마다 쓰기도 하고 안 쓰기도 한다("로 금 5,000,000원", "로 3,000,000원").
    private static final Pattern TRANSFER = Pattern.compile(
            "(?:(?<=에서)|(?<=원[,.，。]))\\s*([A-Za-z가-힣]+?)\\s*(\\d[\\d-]+\\d)\\(?예금주\\s*([가-힣]+)\\)로\\s*(?:금\\s*)?(?:(\\d+)회\\s*합계\\s*)?([\\d,]+원)");

    private FormFieldExtractor() {
    }

    // ---- 신청서 ----

    public static ReliefFormFields reliefForm(List<ReadLine> lines) {
        Found<String> name = null;
        Found<String> victimAccount = null;
        Found<String> victimBank = null;
        List<ReliefFormTransfer> transfers = new ArrayList<>();
        List<Indexed> all = indexed(lines).stream().flatMap(source -> reliefCells(source.line()).stream()
                .map(cell -> new Indexed(source.seq(), cell))).toList();
        for (int page : lines.stream().map(ReadLine::page).distinct().sorted().toList()) {
            List<Indexed> pageLines = all.stream().filter(l -> l.page() == page).toList();
            List<Indexed> holders = pageLines.stream().filter(l -> compact(l).equals("명의인"))
                    .sorted(Comparator.comparingDouble(FormFieldExtractor::centerY)).toList();
            if (name == null) {
                name = pageLines.stream().filter(l -> compact(l).equals("성명")).findFirst()
                        .map(label -> rightOf(pageLines, label, NAME)).orElse(null);
            }
            if (victimBank == null) {
                victimBank = pageLines.stream().filter(l -> compact(l).equals("개설점포")).findFirst()
                        .flatMap(branch -> pageLines.stream()
                                .filter(l -> compact(l).equals("금융회사등") && sameRow(l, branch)).findFirst())
                        .map(label -> rightOf(pageLines, label, BANK)).orElse(null);
            }
            if (victimAccount == null && !holders.isEmpty()) {
                victimAccount = accountInRow(pageLines, holders.get(0));
            }
            if (holders.size() >= 2) {
                transfers.add(transfer(page, pageLines, holders.get(0), holders.get(1)));
            }
        }
        return new ReliefFormFields(name, victimAccount, victimBank, List.copyOf(transfers));
    }

    static List<ReadLine> reliefCells(ReadLine line) {
        String text = line.text();
        Matcher label = RELIEF_CELL_LABEL.matcher(text);
        if (!label.find()) return List.of(line);

        var cells = new ArrayList<ReadLine>();
        if (!text.substring(0, label.start()).isBlank()) {
            Matcher account = BANK_ACCOUNT_ROW.matcher(text).region(0, label.start());
            if (!account.find() || !text.substring(0, account.start()).isBlank()
                    || !text.substring(account.end(), label.start()).isBlank()) return List.of(line);
            if (account.group(1) != null) addCell(cells, line, account.start(1), account.end(1));
            addCell(cells, line, account.start(2), account.end(2));
        }

        int valueStart;
        do {
            addCell(cells, line, label.start(), label.end());
            valueStart = label.end();
            boolean nextLabel = label.find();
            addCell(cells, line, valueStart, nextLabel ? label.start() : text.length());
            if (!nextLabel) break;
        } while (true);
        return cells.size() > 1 ? cells : List.of(line);
    }

    private static void addCell(List<ReadLine> cells, ReadLine line, int start, int end) {
        String text = line.text().substring(start, end).replaceFirst("^\\s*[:：]?\\s*", "").stripTrailing();
        if (text.isBlank()) return;
        Bbox box = line.bbox();
        double widthPerCharacter = box.w() / line.text().length();
        cells.add(new ReadLine(line.page(), new Bbox(box.x() + start * widthPerCharacter, box.y(),
                (end - start) * widthPerCharacter, box.h()), text));
    }

    private static ReliefFormTransfer transfer(int page, List<Indexed> pageLines, Indexed victimHolder, Indexed fraudHolder) {
        Found<String> bank = pageLines.stream().filter(l -> sameRow(l, fraudHolder) && BANK.matcher(l.text()).find())
                .findFirst().map(l -> new Found<>(l.text(), l.seq())).orElse(null);
        // 첫째와 둘째 명의인 사이 띠에 첫 거래 일시와 합계 금액이 있다(라벨 줄 자체는 빼려고 줄 높이만큼 안쪽에서 자른다).
        double top = centerY(victimHolder) + victimHolder.line().bbox().h();
        double bottom = centerY(fraudHolder) - fraudHolder.line().bbox().h();
        List<Indexed> band = pageLines.stream().filter(l -> centerY(l) > top && centerY(l) < bottom)
                .sorted(Comparator.comparingDouble((Indexed l) -> Math.round(centerY(l) * 100) / 100.0)
                        .thenComparingDouble(l -> l.line().bbox().x()))
                .toList();
        Joined joined = join(band, " ");
        return new ReliefFormTransfer(page, bank, accountInRow(pageLines, fraudHolder),
                rightOf(pageLines, fraudHolder, NAME), dateTime(joined), firstAmount(joined));
    }

    private static Found<String> accountInRow(List<Indexed> pageLines, Indexed holder) {
        return pageLines.stream().filter(l -> sameRow(l, holder) && ACCOUNT.matcher(l.text().strip()).matches())
                .findFirst().map(l -> new Found<>(l.text().strip(), l.seq())).orElse(null);
    }

    private static Found<LocalDateTime> dateTime(Joined joined) {
        Matcher m = DATE_TIME.matcher(joined.text());
        if (!m.find()) {
            return null;
        }
        LocalDate date = TimeNormalizer.date(m.group(1), 0);
        LocalTime time = TimeNormalizer.time(m.group(2).replaceAll("\\s+", ""));
        return date == null || time == null ? null : new Found<>(LocalDateTime.of(date, time), joined.seqAt(m.start()));
    }

    private static Found<Long> firstAmount(Joined joined) {
        return AmountNormalizer.find(joined.text()).stream().findFirst()
                .map(a -> new Found<>(a.won(), joined.seqAt(joined.text().indexOf(a.text())))).orElse(null);
    }

    // ---- 확인원 ----

    public static PoliceReportFields policeReport(List<ReadLine> lines) {
        List<Indexed> all = indexed(lines);
        Found<String> issueNumber = whole(all, ISSUE_NUMBER);
        Found<String> issuer = whole(all, ISSUER);
        Found<String> name = all.stream().filter(l -> compact(l).equals("성명")).findFirst()
                .map(label -> rightOf(all, label, NAME)).orElse(null);

        Joined flat = join(all, " ");
        Matcher caseNumber = CASE_NUMBER.matcher(flat.text());
        Matcher damage = DAMAGE.matcher(flat.text());

        Joined body = join(overview(all), "");
        Matcher victimAccount = VICTIM_ACCOUNT.matcher(body.text());
        List<PoliceTransfer> transfers = new ArrayList<>();
        Matcher transfer = TRANSFER.matcher(body.text());
        while (transfer.find()) {
            transfers.add(new PoliceTransfer(body.seqAt(transfer.start(1)), transfer.group(1), transfer.group(2), transfer.group(3),
                    transfer.group(4) == null ? 1 : Integer.parseInt(transfer.group(4)), won(transfer.group(5))));
        }
        return new PoliceReportFields(issueNumber, issuer, name,
                caseNumber.find() ? new Found<>(caseNumber.group(1), flat.seqAt(caseNumber.start(1))) : null,
                damage.find() ? new Found<>(won(damage.group(1)), flat.seqAt(damage.start(1))) : null,
                victimAccount.find() ? new Found<>(victimAccount.group(1), body.seqAt(victimAccount.start(1))) : null,
                List.copyOf(transfers));
    }

    /**
     * 서류 글에 적힌 계좌번호(숫자만). 줄을 구분자 없이 이어 붙여 찾는다. OCR이 계좌를 줄 가운데서 끊기도 해서다.
     */
    static Set<String> accountsIn(List<ReadLine> lines) {
        return ACCOUNT.matcher(join(indexed(lines), "").text()).results()
                .map(m -> AccountNumbers.digits(m.group())).collect(Collectors.toSet());
    }

    private static List<Indexed> overview(List<Indexed> all) {
        List<Indexed> contents = new ArrayList<>();
        boolean foundHeading = false;
        for (Indexed line : all) {
            String text = line.text();
            if (!foundHeading) {
                Matcher heading = POLICE_NARRATIVE.matcher(text);
                if (!heading.find()) continue;
                foundHeading = true;
                text = text.substring(heading.end());
                if (text.isBlank()) continue;
            }
            contents.add(new Indexed(line.seq(), new ReadLine(line.page(), line.line().bbox(), text)));
            if (text.endsWith("신고임.")) break;
        }
        return contents;
    }

    private static long won(String amount) {
        return AmountNormalizer.find(amount).get(0).won();
    }

    private static Found<String> whole(List<Indexed> all, Pattern pattern) {
        return all.stream().filter(l -> pattern.matcher(l.text()).matches()).findFirst()
                .map(l -> new Found<>(l.text(), l.seq())).orElse(null);
    }

    // ---- 신분증 ----

    /** 주민등록번호가 보이는 첫 줄을 기준으로 읽는다. 이름 줄은 그 줄 앞에서 가장 가까운 이름 모양 줄(신분증 제목은 제외)이다. */
    public static IdCardFields idCard(List<ReadLine> lines) {
        List<Indexed> all = indexed(lines);
        Indexed rrnLine = all.stream().filter(l -> RRN.matcher(l.text()).find()).findFirst().orElse(null);
        if (rrnLine == null) {
            return new IdCardFields(null, null, null);
        }
        Found<String> name = all.stream().filter(l -> l.seq() < rrnLine.seq() && l.page() == rrnLine.page())
                .filter(l -> NAME.matcher(idCardName(l)).matches() && !ApplicationDocumentCheck.isIdTitle(l.text()))
                .reduce((first, second) -> second).map(l -> new Found<>(idCardName(l), l.seq())).orElse(null);
        Found<LocalDate> issueDate = all.stream().filter(l -> l.seq() > rrnLine.seq() && l.page() == rrnLine.page()
                        && FULL_DATE.matcher(l.text().strip()).matches())
                .findFirst().map(l -> {
                    LocalDate date = TimeNormalizer.date(l.text(), 0);
                    return date == null ? null : new Found<>(date, l.seq());
                }).orElse(null);
        return new IdCardFields(name, birthDateOf(rrnLine.text(), rrnLine.seq()), issueDate);
    }

    /** 이름 줄의 공백과, 끝에 붙은 한자 괄호("김우리(金宇利)")를 뗀 글. 괄호 안에 한글이 있으면 떼지 않는다. */
    private static String idCardName(Indexed l) {
        return compact(l).replaceFirst("\\((?![^)]*[가-힣])[^)]*\\)$", "");
    }

    /** 주민번호(앞 6자리-일곱째 자리 이상)에서 생년월일. 일곱째 자리가 1~8이 아니거나 없는 날짜면 null. 이 계산의 주인이다. */
    private static Found<LocalDate> birthDateOf(String rrnText, int seq) {
        Matcher m = RRN.matcher(rrnText);
        if (!m.find()) {
            return null;
        }
        int century = switch (m.group(2).charAt(0)) {
            case '1', '2', '5', '6' -> 1900;
            case '3', '4', '7', '8' -> 2000;
            default -> -1;
        };
        if (century < 0) {
            return null;
        }
        String front = m.group(1);
        try {
            return new Found<>(LocalDate.of(century + Integer.parseInt(front.substring(0, 2)), Integer.parseInt(front.substring(2, 4)),
                    Integer.parseInt(front.substring(4, 6))), seq);
        } catch (DateTimeException e) {
            return null;
        }
    }

    // ---- 위치 ----

    /** 라벨 오른쪽, 같은 행에서 pattern에 맞는 가장 가까운 줄(같은 쪽만). */
    private static Found<String> rightOf(List<Indexed> candidates, Indexed label, Pattern pattern) {
        Predicate<Indexed> right = l -> l.page() == label.page()
                && l.line().bbox().x() > label.line().bbox().x() + label.line().bbox().w() * 0.5
                && sameRow(l, label) && pattern.matcher(l.text()).find() && !isLabel(l.text());
        return candidates.stream().filter(right).min(Comparator.comparingDouble(l -> l.line().bbox().x()))
                .map(l -> new Found<>(l.text(), l.seq())).orElse(null);
    }

    /** 서식의 칸 이름 줄인가(공백과 끝의 ":" 무시). 신청서 증거 읽기(ApplicationEvidenceExtractor)도 같이 쓴다. */
    static boolean isLabel(String text) {
        return LABELS.contains(text.replaceAll("\\s+", "").replaceAll("[:：]$", ""));
    }

    private static boolean sameRow(Indexed a, Indexed b) {
        return sameRow(a.line(), b.line());
    }

    /** 같은 행인지: 세로 가운데 차이가 두 줄 높이 중 큰 값보다 작다(쪽이 같은지는 부르는 쪽이 본다). 신청서 증거 읽기(ApplicationEvidenceExtractor)도 같이 쓴다. */
    static boolean sameRow(ReadLine a, ReadLine b) {
        return Math.abs(centerY(a) - centerY(b)) < Math.max(a.bbox().h(), b.bbox().h());
    }

    private static double centerY(ReadLine l) {
        return l.bbox().y() + l.bbox().h() / 2;
    }

    private static double centerY(Indexed l) {
        return centerY(l.line());
    }

    private static String compact(Indexed l) {
        return l.text().replace(" ", "");
    }

    // ---- 줄 번호 ----

    private record Indexed(int seq, ReadLine line) {
        int page() {
            return line.page();
        }

        String text() {
            return line.text();
        }
    }

    private static List<Indexed> indexed(List<ReadLine> lines) {
        List<Indexed> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            out.add(new Indexed(i + 1, lines.get(i)));
        }
        return out;
    }

    /** 줄들을 구분자로 이은 글. 글 속 위치가 몇 번 줄인지 알기 위해 줄마다 시작 위치를 둔다. */
    private record Joined(String text, List<Integer> starts, List<Integer> seqs) {
        int seqAt(int offset) {
            int found = 0;
            for (int i = 0; i < starts.size() && starts.get(i) <= offset; i++) {
                found = seqs.get(i);
            }
            return found;
        }
    }

    private static Joined join(List<Indexed> lines, String separator) {
        StringBuilder text = new StringBuilder();
        List<Integer> starts = new ArrayList<>();
        List<Integer> seqs = new ArrayList<>();
        for (Indexed l : lines) {
            if (!text.isEmpty()) {
                text.append(separator);
            }
            starts.add(text.length());
            seqs.add(l.seq());
            text.append(l.text());
        }
        return new Joined(text.toString(), starts, seqs);
    }
}
