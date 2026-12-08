package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.TestFiles;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadWord;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class DocumentMaskerTest {

    private static final int SIZE = 1000;

    private final DocumentMasker masker = new DocumentMasker();

    // 흰 이미지 위에서 칠해진 곳은 검게 보인다. 줄은 단어 하나로 만든다.
    private static ReadLine line(String text, double x, double y, double w, double h) {
        Bbox bbox = new Bbox(x, y, w, h);
        return new ReadLine(1, bbox, text, List.of(new ReadWord(text, bbox)));
    }

    private BufferedImage mask(ReadLine... lines) throws IOException {
        var copy = masker.mask(whitePng(), List.of(lines));
        assertThat(copy.mimeType()).isEqualTo("image/png");
        return ImageIO.read(new ByteArrayInputStream(copy.bytes()));
    }

    private static byte[] whitePng() throws IOException {
        var image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, SIZE, SIZE);
        g.dispose();
        var out = new java.io.ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static boolean black(BufferedImage image, double x, double y) {
        return (image.getRGB((int) (x * SIZE), (int) (y * SIZE)) & 0xFFFFFF) == 0;
    }

    @Test
    void 주민등록번호는_성별_자리를_남기고_뒷자리_나머지_6자리만_칠한다() throws IOException {
        // 14글자가 x 0.1~0.5에 걸쳐 있다. 뒷자리 첫 글자(성별)는 0.3~0.329, 나머지 6자리는 0.329~0.5
        BufferedImage image = mask(line("900101-1234567", 0.1, 0.1, 0.4, 0.05));

        assertThat(black(image, 0.4, 0.125)).isTrue();
        assertThat(black(image, 0.48, 0.125)).isTrue();
        assertThat(black(image, 0.15, 0.125)).isFalse();
        assertThat(black(image, 0.25, 0.125)).isFalse();
        assertThat(black(image, 0.31, 0.125)).isFalse();
    }

    @Test
    void 공백이_섞인_주민등록번호도_뒷자리만_칠한다() throws IOException {
        BufferedImage image = mask(line("900101 - 1234567", 0.1, 0.1, 0.32, 0.05));

        assertThat(black(image, 0.4, 0.125)).isTrue();
        assertThat(black(image, 0.15, 0.125)).isFalse();
        assertThat(black(image, 0.285, 0.125)).isFalse();
    }

    @Test
    void 계좌번호는_마지막_4자리_영역을_남기고_칠한다() throws IOException {
        // 15글자가 0.1~0.5. 마지막 4자리(9105)는 0.1+0.4*11/15 이후
        BufferedImage image = mask(line("1002-384-729105", 0.1, 0.1, 0.4, 0.05));

        assertThat(black(image, 0.18, 0.125)).isTrue();
        assertThat(black(image, 0.35, 0.125)).isTrue();
        assertThat(black(image, 0.46, 0.125)).isFalse();
        assertThat(black(image, 0.49, 0.125)).isFalse();
    }

    @Test
    void 휴대전화는_가운데_자리를_칠한다() throws IOException {
        // 13글자가 0.1~0.49. 가운데 4자리는 4~8번째 글자
        BufferedImage image = mask(line("010-2847-5931", 0.1, 0.1, 0.39, 0.05));

        assertThat(black(image, 0.25, 0.125)).isTrue();
        assertThat(black(image, 0.12, 0.125)).isFalse();
        assertThat(black(image, 0.47, 0.125)).isFalse();
    }

    @Test
    void 날짜_시각_금액_일반전화는_가리지_않는다() throws IOException {
        BufferedImage image = mask(
                line("2024-05-12", 0.1, 0.1, 0.2, 0.05),
                line("2024-05-12 14:30", 0.1, 0.2, 0.3, 0.05),
                line("1,000,000원", 0.1, 0.3, 0.2, 0.05),
                line("1000000000원", 0.1, 0.4, 0.2, 0.05),
                line("02-1234-5678", 0.1, 0.5, 0.2, 0.05));

        for (double y : new double[] {0.125, 0.225, 0.325, 0.425, 0.525}) {
            assertThat(black(image, 0.15, y)).as("y=%s", y).isFalse();
            assertThat(black(image, 0.25, y)).as("y=%s", y).isFalse();
        }
    }

    @Test
    void 날짜_모양이_들어_있는_숫자_사이에_낀_계좌번호도_가린다() throws IOException {
        // 6-2-6, 3-6-2-3 형식. 가운데 "3456-12-12"가 날짜로 오인돼 지워지면 남은 숫자가 10자리 미만이 된다.
        BufferedImage image = mask(
                line("123456-12-123456", 0.1, 0.1, 0.4, 0.05),
                line("123-123456-12-123", 0.1, 0.2, 0.4, 0.05));

        for (double y : new double[] {0.125, 0.225}) {
            assertThat(black(image, 0.2, y)).as("y=%s", y).isTrue();
            assertThat(black(image, 0.3, y)).as("y=%s", y).isTrue();
        }
    }

    @Test
    void 날짜_옆에_있는_계좌번호는_가린다() throws IOException {
        BufferedImage image = mask(line("2024-05-12 110-123-456789", 0.1, 0.1, 0.5, 0.05));

        assertThat(black(image, 0.4, 0.125)).isTrue();
        assertThat(black(image, 0.12, 0.125)).isFalse();
    }

    @Test
    void 여러_단어_줄은_개인정보가_있는_단어만_칠한다() throws IOException {
        var line = new ReadLine(1, new Bbox(0.1, 0.1, 0.8, 0.05), "계좌 1002-384-729105 입금",
                List.of(new ReadWord("계좌", new Bbox(0.1, 0.1, 0.1, 0.05)),
                        new ReadWord("1002-384-729105", new Bbox(0.3, 0.1, 0.4, 0.05)),
                        new ReadWord("입금", new Bbox(0.8, 0.1, 0.1, 0.05))));

        BufferedImage image = mask(line);

        assertThat(black(image, 0.4, 0.125)).isTrue();
        assertThat(black(image, 0.15, 0.125)).isFalse();
        assertThat(black(image, 0.85, 0.125)).isFalse();
    }

    @Test
    void 단어_위치가_없는_줄은_줄_전체_박스를_글자_수_비율로_잘라_칠한다() throws IOException {
        BufferedImage image = mask(new ReadLine(1, new Bbox(0.1, 0.1, 0.4, 0.05), "900101-1234567"));

        assertThat(black(image, 0.4, 0.125)).isTrue();
        assertThat(black(image, 0.15, 0.125)).isFalse();
    }

    @Test
    void 신분증_제목이_있어도_얼굴_자리는_칠하지_않는다() throws IOException {
        // 카드 글자 영역 x 0.1~0.6. 본인 대조에 쓰므로 오른쪽(주민등록증)과 왼쪽(운전면허증) 어디도 칠하지 않는다.
        BufferedImage idCard = mask(
                line("주민등록증", 0.1, 0.1, 0.2, 0.05),
                line("홍길동", 0.1, 0.3, 0.2, 0.05),
                line("발급 완료", 0.1, 0.55, 0.5, 0.05));
        BufferedImage license = mask(
                line("운전면허증", 0.3, 0.1, 0.2, 0.05),
                line("홍길동", 0.1, 0.3, 0.2, 0.05),
                line("발급 완료", 0.1, 0.55, 0.5, 0.05));

        for (BufferedImage image : List.of(idCard, license)) {
            for (double x : new double[] {0.02, 0.15, 0.5, 0.58, 0.65}) {
                assertThat(black(image, x, 0.4)).as("x=%s", x).isFalse();
            }
        }
    }

    @Test
    void 주소_라벨_뒤_값은_시도까지_전체를_칠하고_라벨은_남긴다() throws IOException {
        // 20글자가 0.1~0.7. "주소: " 4글자는 0.1~0.22, 값은 0.22부터
        BufferedImage image = mask(line("주소: 서울특별시 강남구 테헤란로 1", 0.1, 0.1, 0.6, 0.05));

        assertThat(black(image, 0.14, 0.125)).isFalse();
        assertThat(black(image, 0.3, 0.125)).isTrue();
        assertThat(black(image, 0.68, 0.125)).isTrue();
    }

    @Test
    void 라벨만_있는_줄은_같은_쪽의_바로_다음_줄을_칠한다() throws IOException {
        BufferedImage image = mask(
                line("주소", 0.1, 0.1, 0.1, 0.05),
                line("서울특별시 강남구 테헤란로 1", 0.1, 0.2, 0.5, 0.05),
                line("김우리", 0.1, 0.3, 0.2, 0.05));

        assertThat(black(image, 0.12, 0.125)).isFalse();
        assertThat(black(image, 0.3, 0.225)).isTrue();
        assertThat(black(image, 0.15, 0.325)).isFalse();
    }

    @Test
    void 신분증_쪽에서는_시도로_시작하는_줄과_이어지는_줄을_칠하고_발급기관과_발급일은_남긴다() throws IOException {
        BufferedImage image = mask(
                line("주민등록증", 0.1, 0.1, 0.2, 0.05),
                line("홍길동", 0.1, 0.2, 0.2, 0.05),
                line("서울특별시 강남구 테헤란로 1", 0.1, 0.3, 0.5, 0.05),
                line("101동 1001호(역삼동)", 0.1, 0.4, 0.4, 0.05),
                line("서울특별시 강남구청장", 0.1, 0.5, 0.4, 0.05),
                line("2024. 05. 12.", 0.1, 0.6, 0.3, 0.05));

        assertThat(black(image, 0.3, 0.325)).isTrue();
        assertThat(black(image, 0.3, 0.425)).isTrue();
        for (double y : new double[] {0.125, 0.225, 0.525, 0.625}) {
            assertThat(black(image, 0.3, y)).as("y=%s", y).isFalse();
        }
    }

    @Test
    void 신분증_주소가_세_줄이면_괄호_줄까지_칠하고_발급일에서_멈춘다() throws IOException {
        BufferedImage image = mask(
                line("주민등록증", 0.1, 0.1, 0.2, 0.05),
                line("김우리", 0.1, 0.2, 0.2, 0.05),
                line("서울특별시 성동구 왕십리로 123,", 0.1, 0.3, 0.5, 0.05),
                line("101동 1004호", 0.1, 0.4, 0.4, 0.05),
                line("(행당동, 한빛아파트)", 0.1, 0.5, 0.4, 0.05),
                line("2015. 3. 2.", 0.1, 0.6, 0.3, 0.05),
                line("서울특별시 성동구청장", 0.1, 0.7, 0.4, 0.05));

        for (double y : new double[] {0.325, 0.425, 0.525}) {
            assertThat(black(image, 0.3, y)).as("y=%s", y).isTrue();
        }
        for (double y : new double[] {0.225, 0.625, 0.725}) {
            assertThat(black(image, 0.3, y)).as("y=%s", y).isFalse();
        }
    }

    @Test
    void 신분증_제목이_없는_쪽의_시도로_시작하는_줄은_칠하지_않는다() throws IOException {
        BufferedImage image = mask(
                line("서울특별시 강남구청장 귀하", 0.1, 0.1, 0.5, 0.05),
                line("101동 1001호(역삼동)", 0.1, 0.2, 0.4, 0.05));

        assertThat(black(image, 0.3, 0.125)).isFalse();
        assertThat(black(image, 0.3, 0.225)).isFalse();
    }

    @Test
    void 전자_PDF_사본은_텍스트_레이어가_없고_개인정보_자리가_칠해진다() throws IOException {
        byte[] pdf = TestFiles.pdf("900101-1234567");
        List<ReadLine> lines = new PdfTextExtractor().extract(pdf).orElseThrow();

        var copy = masker.mask(pdf, lines);

        assertThat(copy.mimeType()).isEqualTo("application/pdf");
        try (PDDocument doc = Loader.loadPDF(copy.bytes())) {
            assertThat(new PDFTextStripper().getText(doc).strip()).isEmpty();
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            BufferedImage page = new PDFRenderer(doc).renderImageWithDPI(0, 72);
            Bbox box = lines.getFirst().bbox();
            int y = (int) ((box.y() + box.h() / 2) * page.getHeight());
            int backDigits = (int) ((box.x() + box.w() * 0.85) * page.getWidth());
            int frontDigits = (int) ((box.x() + box.w() * 0.15) * page.getWidth());
            assertThat(page.getRGB(backDigits, y) & 0xFFFFFF).isLessThan(0x404040);
            assertThat(isBlackAround(page, frontDigits, y)).isFalse();
        }
    }

    // 앞자리는 글자라 어두운 점은 있어도 박스처럼 한 줄이 전부 검지는 않다.
    private static boolean isBlackAround(BufferedImage page, int x, int y) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                if ((page.getRGB(x + dx, y + dy) & 0xFFFFFF) > 0x404040) {
                    return false;
                }
            }
        }
        return true;
    }

    @Test
    void 쪽마다_사본_쪽이_만들어진다() throws IOException {
        byte[] pdf = TestFiles.pdf("first", "second");

        var copy = masker.mask(pdf, new PdfTextExtractor().extract(pdf).orElseThrow());

        try (PDDocument doc = Loader.loadPDF(copy.bytes())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
        }
    }
}
