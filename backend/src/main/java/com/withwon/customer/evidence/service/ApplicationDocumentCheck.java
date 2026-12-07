package com.withwon.customer.evidence.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Police;
import com.withwon.integration.ai.service.ApplicationEvidenceExtractor.Relief;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

public final class ApplicationDocumentCheck {
    private static final Pattern RELIEF_TITLE = Pattern.compile("(?:전기통신금융사기)?피해구제신청서(?:사본)?");
    private static final Pattern POLICE_TITLE = Pattern.compile("사건사고사실확인[원서](?:사본)?");
    private static final Pattern ID_TITLE = Pattern.compile("(?:주민등록증|(?:자동차)?운전면허증|여권|외국인등록증|국내거소신고증|영주증|청소년증|국가보훈등록증|장애인등록증)"
            + "(?:사본|복사본|앞면|뒷면|PASSPORT|DRIVER'?SLICENSE|RESIDENCECARD)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PASSPORT_MRZ = Pattern.compile("P<[A-Z]{3}[A-Z<]{5,}");
    private static final Pattern OTHER_TITLE = Pattern.compile("(?:비대면금융사고)?(?:책임분담|자율배상)신청서|문진표|거래내역서|계좌이체확인증|이체확인증|송금확인증");
    private static final Pattern ID_VALUE = Pattern.compile("(?<!\\d)(?:\\d{6}\\s*[-–]\\s*[0-9*○●×xX]{0,7}|\\d{13})(?!\\d)"
            + "|\\d{4}\\s*[.년/-]\\s*\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}"
            + "|\\d{2}[-–]\\d{2}[-–]\\d{6}[-–]\\d{2}|[A-Z]\\d{3}[A-Z0-9]{5}");

    private ApplicationDocumentCheck() {}

    record Result(Relief relief, Police police, String code, String message) {}
    private record Title(DocumentType type, String label) {}

    static Result check(DocumentType expected, List<ReadLine> lines) {
        if (lines.stream().noneMatch(line -> line.text().codePoints().anyMatch(Character::isLetterOrDigit))) {
            return issue("EMPTY_DOCUMENT", "내용을 읽을 수 없는 빈 문서이거나 글자가 보이지 않아요. 내용이 선명한 파일을 올려 주세요.");
        }
        Title title = readTitle(lines);
        if (title != null && title.type() != expected) {
            return wrongDocument(expected, title.label());
        }
        boolean hasTitle = title != null;
        return switch (expected) {
            case RELIEF_APPLICATION -> checkRelief(lines, hasTitle);
            case INCIDENT_CONFIRMATION -> checkPolice(lines, hasTitle);
            case ID_CARD -> checkId(lines, hasTitle);
            default -> throw new IllegalArgumentException("Unsupported application document type.");
        };
    }

    private static Result checkRelief(List<ReadLine> lines, boolean hasTitle) {
        Relief relief = ApplicationEvidenceExtractor.relief(lines);
        boolean filled = !relief.name().isBlank() || !relief.narrative().isBlank()
                || relief.transfers().stream().anyMatch(transfer -> transfer.amount() > 0);
        boolean hasReliefSection = lines.stream().anyMatch(line -> compact(line.text()).startsWith("피해구제신청사유"));
        if (filled && (hasTitle || hasReliefSection && !relief.debitAccount().isBlank())) return new Result(relief, null, null, null);
        return hasTitle || hasReliefSection ? issue("MISSING_FIELDS", "피해구제신청서의 신청인 성명과 피해 거래 내역이 보여야 해요.")
                : wrongDocument(DocumentType.RELIEF_APPLICATION, null);
    }

    private static Result checkPolice(List<ReadLine> lines, boolean hasTitle) {
        Police police = ApplicationEvidenceExtractor.police(lines);
        boolean hasCaseNumber = !police.reportNumber().isBlank();
        boolean hasReportSection = !police.agency().isBlank() && !police.narrative().isBlank();
        boolean filled = hasCaseNumber || !police.reportDate().isBlank() || !police.narrative().isBlank();
        if (filled && (hasTitle || hasReportSection)) return new Result(null, police, null, null);
        return hasTitle || hasReportSection ? issue("MISSING_FIELDS", "사건사고사실확인원의 접수번호나 신고 정보가 보여야 해요.")
                : wrongDocument(DocumentType.INCIDENT_CONFIRMATION, null);
    }

    private static Result checkId(List<ReadLine> lines, boolean hasTitle) {
        boolean hasValue = lines.stream().map(ReadLine::text).map(text -> Normalizer.normalize(text, Normalizer.Form.NFKC))
                .anyMatch(text -> ID_VALUE.matcher(text).find() || PASSPORT_MRZ.matcher(text).find());
        if (hasTitle && hasValue) return new Result(null, null, null, null);
        return hasTitle ? issue("MISSING_FIELDS", "신분증의 생년월일이나 발급 정보가 보이는 사본을 올려 주세요.")
                : wrongDocument(DocumentType.ID_CARD, null);
    }

    /**
     * 서류 첫 쪽 위쪽의 제목으로 본 서류 종류. 제목 영역(첫 쪽 위 42%) 안의 줄 하나나 이어진 두 줄이 제목이고, 못 찾으면 null이다.
     * 다른 서식(책임분담신청서, 거래내역서 등)이면 EVIDENCE다. 사전 점검(UploadPrecheckService)도 이 판정을 쓴다.
     */
    public static DocumentType titleOf(List<ReadLine> lines) {
        Title title = readTitle(lines);
        return title == null ? null : title.type();
    }

    private static Title readTitle(List<ReadLine> lines) {
        int firstPage = lines.stream().mapToInt(ReadLine::page).min().orElse(1);
        var top = lines.stream().filter(line -> line.page() == firstPage && line.bbox().y() <= 0.42)
                .sorted(Comparator.comparingDouble(line -> line.bbox().y())).map(ReadLine::text).toList();
        for (int index = 0; index < top.size(); index++) {
            Title title = titleType(top.get(index));
            if (title != null) return title;
            if (index + 1 < top.size()) {
                title = titleType(top.get(index) + top.get(index + 1));
                if (title != null) return title;
            }
        }
        return lines.stream().anyMatch(line -> PASSPORT_MRZ.matcher(compact(line.text())).find())
                ? new Title(DocumentType.ID_CARD, "여권") : null;
    }

    private static Title titleType(String text) {
        String title = compact(text);
        if (RELIEF_TITLE.matcher(title).matches()) return new Title(DocumentType.RELIEF_APPLICATION, "피해구제신청서");
        if (POLICE_TITLE.matcher(title).matches()) return new Title(DocumentType.INCIDENT_CONFIRMATION, "사건사고사실확인원");
        if (isIdTitle(text)) return new Title(DocumentType.ID_CARD, "신분증");
        if (OTHER_TITLE.matcher(title).matches()) return new Title(DocumentType.EVIDENCE, text.strip());
        return null;
    }

    /** 줄 하나가 신분증 제목(주민등록증, 운전면허증, 여권 등)이나 여권 MRZ인지. 사전 점검(UploadPrecheckService)도 같은 목록을 쓴다. */
    public static boolean isIdTitle(String text) {
        String title = compact(text);
        return ID_TITLE.matcher(title).matches() || PASSPORT_MRZ.matcher(title).find();
    }

    private static String compact(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("[\\s·ㆍ:：(),]+", "");
    }

    private static Result wrongDocument(DocumentType expected, String actualTitle) {
        if (actualTitle != null) {
            return issue("WRONG_DOCUMENT", "잘못된 서류예요. " + actualTitle + "로 읽혔어요. " + expected.label() + " 파일을 올려 주세요.");
        }
        return issue("WRONG_DOCUMENT", expected.label() + "인지 확인할 수 없어요. 해당 서류의 제목과 내용이 보이는 파일을 올려 주세요.");
    }

    private static Result issue(String code, String message) {
        return new Result(null, null, code, message);
    }
}
