package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadWord;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

/**
 * 읽은 서류(ReadLine)에서 개인정보 위치를 찾아 검게 칠한 사본을 만든다. 원본은 건드리지 않는다.
 *
 * <p>사본은 쪽을 그림으로 그려 담는다. 전자 PDF는 박스만 덮으면 텍스트 레이어가 그대로 남아 복사하면 나오므로,
 * PDF는 쪽마다 150 DPI 그림으로 렌더링해 칠한 뒤 그림만 담은 새 PDF(JPEG 압축)로 만든다. PNG/JPG는 PNG로 낸다.
 *
 * <p>가리는 규칙(정규식은 이 클래스가 유일한 주인이다). 놓치는 것보다 더 가리는 쪽을 택했다. 사본에서 정상 값이 조금
 * 더 가려지는 것은 원본을 열면 되지만, 새어 나간 개인정보는 되돌릴 수 없기 때문이다.
 * <ul>
 *   <li>주민등록번호, 외국인등록번호: 뒷자리 첫 숫자(성별)는 남기고 나머지 6자리. 뒷자리 첫 숫자가 1~8이 아니면
 *       주민번호로 보지 않고 계좌번호 규칙으로 넘긴다.</li>
 *   <li>계좌번호: 하이픈이나 공백이 섞인 숫자 10~16자리에서 마지막 4자리만 남기고 가린다.
 *       날짜, 시각, 쉼표 금액, "숫자+원", 일반 전화번호는 먼저 걸러 계좌로 오인하지 않는다.</li>
 *   <li>휴대전화 01X: 가운데 자리.</li>
 *   <li>주소: 시·도까지 포함해 값 전체를 가린다. 시·도와 시·군·구만 남아도 이름, 생년월일과 합치면 사람을 좁힐 수 있고,
 *       직원은 필요하면 원본 보기로 확인할 수 있기 때문이다.
 *     <ul>
 *       <li>라벨 규칙(모든 서류): 공백을 뺀 줄이 "주소", "주소지", "현주소", "거주지"로 시작하면 라벨과 ":" 뒤 값을 가린다.
 *           줄이 라벨뿐이면 같은 쪽의 바로 다음 줄을 가린다(PDFBox와 CLOVA 모두 표의 셀을 따로 끊는다).</li>
 *       <li>신분증 쪽 규칙(주민등록증이나 운전면허증 제목이 있는 쪽만): 시·도 이름으로 시작하는 줄을 주소 첫 줄로 보고
 *           통째로 가리고, 뒤따르는 줄이 동, 호, 층, 번지, 로, 길이나 괄호가 든 날짜 아닌 줄이면 그런 줄이 끝날 때까지 가린다
 *           (발급일이나 발급기관 줄에서 멈춘다).
 *           "청장", "시장", "군수", "지사"로 끝나는 발급기관 줄은 주소가 아니다. 제목이 없는 쪽에서는 쓰지 않아
 *           신청서의 "서울특별시 강남구청장 귀하" 같은 줄은 건드리지 않는다.</li>
 *     </ul></li>
 * </ul>
 *
 * <p>신분증 얼굴 사진은 본인 대조에 쓰므로 가리지 않고 남긴다.
 *
 * <p>주소 규칙의 한계: 라벨 없는 본문 속 주소, 시·도로 시작하지 않는 주소("강남구 ..."), 신분증 주소 중간에 동, 호, 로, 길이나
 * 괄호가 없는 줄이 끼면 그 줄부터는 못 찾는다. 반대로 시·도 이름으로 시작하는 이름(예: "경기영")이 신분증 쪽에 있으면 같이 가려진다.
 *
 * <p>단어 위치를 모르는 줄(words가 비었거나 줄 text에서 단어를 찾지 못하는 줄)은 줄 전체 박스를 글자 수 비율로 잘라 쓴다.
 */
@Component
public class DocumentMasker {

    public record MaskedCopy(byte[] bytes, String mimeType) {
    }

    private static final float RENDER_DPI = 150f;
    private static final float JPEG_QUALITY = 0.75f;
    // 글자 가장자리가 박스 밖으로 비치지 않게 박스를 높이의 이만큼씩 사방으로 넓힌다.
    private static final double TEXT_PADDING = 0.15;
    private static final int ID_TITLE_MAX_LENGTH = 12;

    private static final Pattern DATE = Pattern.compile("(?<!\\d)\\d{4}\\s?[-./]\\s?\\d{1,2}\\s?[-./]\\s?\\d{1,2}(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)\\d{1,2}:\\d{2}(:\\d{2})?(?!\\d)");
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\d,])\\d{1,3}(,\\d{3})+(?!\\d)|(?<!\\d)\\d+\\s*원");
    private static final Pattern LANDLINE = Pattern.compile("(?<!\\d)0(?:2|[3-6]\\d)-\\d{3,4}-\\d{4}(?!\\d)");
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("(?<!\\d)\\d{6}\\s*-?\\s*[1-8](\\d{6})(?!\\d)");
    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)01\\d[- ]?(\\d{3,4})[- ]?\\d{4}(?!\\d)");
    private static final Pattern ACCOUNT = Pattern.compile("(?<![\\d,.-])\\d(?:[ -]?\\d){9,15}(?![\\d-])");

    private static final List<String> ADDRESS_LABELS = List.of("주소지", "현주소", "거주지", "주소");
    private static final List<String> REGIONS = List.of("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원",
            "충북", "충남", "전북", "전남", "경북", "경남", "제주", "충청북도", "충청남도", "전라북도", "전라남도", "경상북도", "경상남도");
    private static final List<String> ISSUER_ENDINGS = List.of("청장", "시장", "군수", "지사");
    private static final Pattern ADDRESS_CONTINUATION = Pattern.compile("[동호층로길(（]|번지");

    // 줄 text 안의 [start, end) 글자 범위
    private record Range(int start, int end) {
    }

    // 줄 text 안의 [start, end) 글자들이 쪽 위에서 차지하는 박스
    private record Piece(int start, int end, Bbox bbox) {
    }

    public MaskedCopy mask(byte[] file, List<ReadLine> lines) {
        Map<Integer, List<Bbox>> covers = covers(lines);
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(file));
            return image != null ? maskImage(image, covers.getOrDefault(1, List.of())) : maskPdf(file, covers);
        } catch (IOException e) {
            throw new UncheckedIOException("마스킹 사본을 만들지 못함", e);
        }
    }

    // ---- 가릴 곳 찾기 ----

    // 쪽 번호 -> 칠할 박스(쪽 대비 비율)
    private static Map<Integer, List<Bbox>> covers(List<ReadLine> lines) {
        Map<Integer, List<Bbox>> covers = new HashMap<>();
        Map<Integer, List<ReadLine>> pages = new HashMap<>();
        for (ReadLine line : lines) {
            pages.computeIfAbsent(line.page(), page -> new ArrayList<>()).add(line);
        }
        pages.forEach((page, pageLines) -> {
            List<Bbox> pageCovers = covers.computeIfAbsent(page, key -> new ArrayList<>());
            List<List<Range>> ranges = new ArrayList<>();
            for (ReadLine line : pageLines) {
                ranges.add(new ArrayList<>(sensitiveRanges(line.text())));
            }
            addAddressRanges(pageLines, ranges);
            for (int i = 0; i < pageLines.size(); i++) {
                List<Piece> pieces = ranges.get(i).isEmpty() ? List.of() : pieces(pageLines.get(i));
                for (Range range : ranges.get(i)) {
                    for (Piece piece : pieces) {
                        slice(piece, range).ifPresent(pageCovers::add);
                    }
                }
            }
        });
        return covers;
    }

    // ---- 주소 ----

    private static void addAddressRanges(List<ReadLine> pageLines, List<List<Range>> ranges) {
        boolean idCardPage = pageLines.stream().anyMatch(line -> isIdTitle(line.text(), "주민등록증") || isIdTitle(line.text(), "운전면허증"));
        for (int i = 0; i < pageLines.size(); i++) {
            String text = pageLines.get(i).text();
            Optional<Range> value = labelValue(text);
            if (value.isPresent()) {
                if (value.get().start() < value.get().end()) {
                    ranges.get(i).add(value.get());
                } else if (i + 1 < pageLines.size()) {
                    ranges.get(i + 1).add(new Range(0, pageLines.get(i + 1).text().length()));
                }
            } else if (idCardPage && isIdAddressStart(text)) {
                ranges.get(i).add(new Range(0, text.length()));
                // 신분증 주소는 "도로명, " / "동 호" / "(법정동, 아파트)"처럼 세 줄로도 나뉘므로 이어지는 줄을 끝까지 따라간다.
                while (i + 1 < pageLines.size() && continuesAddress(pageLines.get(i + 1).text())) {
                    i++;
                    ranges.get(i).add(new Range(0, pageLines.get(i).text().length()));
                }
            }
        }
    }

    // 줄이 주소 라벨로 시작하면 라벨과 ":" 뒤의 값 범위를 돌려준다. 값이 없으면 빈 범위(start == end)다.
    private static Optional<Range> labelValue(String text) {
        String compact = text.replaceAll("\\s", "");
        for (String label : ADDRESS_LABELS) {
            if (compact.startsWith(label)) {
                int seen = 0;
                int index = 0;
                while (seen < label.length()) {
                    if (!Character.isWhitespace(text.charAt(index))) {
                        seen++;
                    }
                    index++;
                }
                while (index < text.length() && (Character.isWhitespace(text.charAt(index)) || text.charAt(index) == ':')) {
                    index++;
                }
                return Optional.of(new Range(index, text.length()));
            }
        }
        return Optional.empty();
    }

    private static boolean isIdAddressStart(String text) {
        String compact = text.replaceAll("\\s", "");
        return REGIONS.stream().anyMatch(compact::startsWith) && ISSUER_ENDINGS.stream().noneMatch(compact::endsWith);
    }

    private static boolean continuesAddress(String text) {
        return ADDRESS_CONTINUATION.matcher(text).find() && !DATE.matcher(text).find() && !isIdAddressStart(text);
    }

    private static List<Range> sensitiveRanges(String text) {
        // 같은 글자를 두 규칙이 겹쳐 잡지 않게, 먼저 걸러낼 것과 잡은 것을 '#'로 지워 가며 규칙을 순서대로 적용한다.
        char[] scan = text.toCharArray();
        for (Pattern notPersonal : List.of(DATE, TIME, AMOUNT, LANDLINE)) {
            blank(notPersonal, scan);
        }
        List<Range> ranges = new ArrayList<>();
        for (Matcher m = RESIDENT_NUMBER.matcher(new String(scan)); m.find(); ) {
            ranges.add(new Range(m.start(1), m.end(1)));
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
        for (Matcher m = MOBILE.matcher(new String(scan)); m.find(); ) {
            ranges.add(new Range(m.start(1), m.end(1)));
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
        for (Matcher m = ACCOUNT.matcher(new String(scan)); m.find(); ) {
            accountPrefix(text, m.start(), m.end()).ifPresent(ranges::add);
        }
        return ranges;
    }

    // 마지막 4자리를 뺀 범위. 숫자가 10~16자리가 아니면 계좌로 보지 않는다.
    private static Optional<Range> accountPrefix(String text, int start, int end) {
        List<Integer> digits = new ArrayList<>();
        for (int i = start; i < end; i++) {
            if (Character.isDigit(text.charAt(i))) {
                digits.add(i);
            }
        }
        if (digits.size() < 10 || digits.size() > 16) {
            return Optional.empty();
        }
        return Optional.of(new Range(digits.getFirst(), digits.get(digits.size() - 5) + 1));
    }

    private static void blank(Pattern pattern, char[] scan) {
        for (Matcher m = pattern.matcher(new String(scan)); m.find(); ) {
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
    }

    // 단어를 줄 text 안에서 앞에서부터 차례로 찾아 위치를 맞춘다. 하나라도 못 찾으면 줄 전체를 한 덩어리로 본다.
    private static List<Piece> pieces(ReadLine line) {
        String text = line.text();
        List<Piece> pieces = new ArrayList<>();
        int cursor = 0;
        for (ReadWord word : line.words()) {
            int start = text.indexOf(word.text(), cursor);
            if (word.text().isEmpty() || start < 0) {
                return List.of(new Piece(0, text.length(), line.bbox()));
            }
            cursor = start + word.text().length();
            pieces.add(new Piece(start, cursor, word.bbox()));
        }
        return pieces.isEmpty() ? List.of(new Piece(0, text.length(), line.bbox())) : pieces;
    }

    // 박스 안에서 range와 겹치는 글자 부분만 글자 수 비율로 잘라 낸다.
    private static Optional<Bbox> slice(Piece piece, Range range) {
        int from = Math.max(piece.start(), range.start());
        int to = Math.min(piece.end(), range.end());
        if (from >= to) {
            return Optional.empty();
        }
        double length = piece.end() - piece.start();
        Bbox box = piece.bbox();
        return Optional.of(new Bbox(box.x() + box.w() * (from - piece.start()) / length, box.y(),
                box.w() * (to - from) / length, box.h()));
    }

    private static boolean isIdTitle(String text, String title) {
        String compact = text.replaceAll("\\s", "");
        return compact.startsWith(title) && compact.length() <= ID_TITLE_MAX_LENGTH;
    }

    // ---- 사본 만들기 ----

    private static MaskedCopy maskPdf(byte[] file, Map<Integer, List<Bbox>> covers) throws IOException {
        try (PDDocument source = Loader.loadPDF(file); PDDocument copy = new PDDocument(); var out = new ByteArrayOutputStream()) {
            PDFRenderer renderer = new PDFRenderer(source);
            for (int i = 0; i < source.getNumberOfPages(); i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, RENDER_DPI, ImageType.RGB);
                paint(image, covers.getOrDefault(i + 1, List.of()));
                float width = image.getWidth() * 72f / RENDER_DPI;
                float height = image.getHeight() * 72f / RENDER_DPI;
                PDPage page = new PDPage(new PDRectangle(width, height));
                copy.addPage(page);
                try (var content = new PDPageContentStream(copy, page)) {
                    content.drawImage(JPEGFactory.createFromImage(copy, image, JPEG_QUALITY), 0, 0, width, height);
                }
            }
            copy.save(out);
            return new MaskedCopy(out.toByteArray(), "application/pdf");
        }
    }

    private static MaskedCopy maskImage(BufferedImage source, List<Bbox> covers) throws IOException {
        // 투명 PNG나 팔레트 이미지도 같은 방식으로 칠하려고 RGB로 옮겨 그린다.
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.drawImage(source, 0, 0, null);
        g.dispose();
        paint(image, covers);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return new MaskedCopy(out.toByteArray(), "image/png");
    }

    private static void paint(BufferedImage image, List<Bbox> covers) {
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLACK);
        for (Bbox b : covers) {
            double pad = b.h() * image.getHeight() * TEXT_PADDING;
            double left = Math.max(0, b.x() * image.getWidth() - pad);
            double top = Math.max(0, b.y() * image.getHeight() - pad);
            double right = Math.min(image.getWidth(), (b.x() + b.w()) * image.getWidth() + pad);
            double bottom = Math.min(image.getHeight(), (b.y() + b.h()) * image.getHeight() + pad);
            g.fillRect((int) Math.floor(left), (int) Math.floor(top),
                    (int) Math.ceil(right - left), (int) Math.ceil(bottom - top));
        }
        g.dispose();
    }
}
